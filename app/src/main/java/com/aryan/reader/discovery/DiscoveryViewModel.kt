/*
 * Episteme Reader - A native Android document reader.
 * Copyright (C) 2026 Episteme
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * mail: epistemereader@gmail.com
 */
package com.aryan.reader.discovery

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.data.AppDatabase
import com.aryan.reader.data.WishlistEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.*
import java.text.Normalizer
import java.time.YearMonth

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class DiscoveryViewModel(application: Application) : AndroidViewModel(application) {
    val query = MutableStateFlow("")
    val showWishlist = MutableStateFlow(false)
    val showScanner = MutableStateFlow(false)
    private val books = MutableStateFlow<List<RecentFileItem>>(emptyList())
    private val connectivity = application.getSystemService(ConnectivityManager::class.java)
    private val client = BedethequeClient(java.io.File(application.cacheDir, "bedetheque"))
    private val openLibraryClient = OpenLibraryClient()
    private val wishlistDao = AppDatabase.getDatabase(application).wishlistDao()
    val wishlist = wishlistDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val wishlistBusy = MutableStateFlow(false)
    val wishlistFailed = MutableStateFlow(false)
    private val retry = MutableStateFlow(0)
    val onlineTab = MutableStateFlow(false)
    val selectedAlbum = MutableStateFlow<ComicAlbum?>(null)
    val detailLoading = MutableStateFlow(false)
    val detailFailed = MutableStateFlow(false)
    val seriesAlbums = MutableStateFlow<List<ComicAlbum>>(emptyList())
    private var detailJob: Job? = null
    private var lastAutomaticIsbn: String? = null
    // [seriesKey] → its bedetheque.com album list: restored from [store], refreshed when stale.
    private val catalogs = MutableStateFlow<Map<String, Catalog>>(emptyMap())
    private val store = SeriesCatalogStore(java.io.File(application.filesDir, "discovery/series-catalogs.json"))
    /** True once [store] has been read into [catalogs]. */
    private val restored = MutableStateFlow(false)
    /** Series whose list is being fetched (main thread only). */
    private val refreshing = mutableSetOf<String>()
    private val saveRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val scanning = MutableStateFlow(false)
    private var scanJob: Job? = null

    init {
        viewModelScope.launch {
            val stored = withContext(Dispatchers.IO) { store.load() }
            // A check that ended before the store was read is newer: keep it.
            catalogs.update { map -> stored.mapValues { (_, it) -> Catalog.Loaded(it.albums, it.checkedAt) } + map }
            restored.value = true
        }
        viewModelScope.launch {
            // A library scan answers a series every half second: write once things settle.
            saveRequests.debounce(2_000).collect {
                val snapshot = catalogs.value.mapNotNull { (key, catalog) ->
                    (catalog as? Catalog.Loaded)?.let { key to StoredCatalog(it.albums, it.checkedAt) }
                }.toMap()
                withContext(Dispatchers.IO) { store.save(snapshot) }
            }
        }
    }
    private val ownership = books.map(ComicOwnershipIndex::build).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ComicOwnershipIndex.Empty)
    internal val selectedLocalBook = combine(ownership, selectedAlbum) { index, album ->
        album?.let { OwnedAlbum(it, index.matchingBook(it)) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    internal val ownedSeriesAlbums = combine(ownership, seriesAlbums) { index, albums ->
        albums.map { OwnedAlbum(it, index.matchingBook(it)) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    internal val seriesOwnership = combine(ownership, seriesAlbums) { index, albums -> index.summary(albums) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SeriesOwnership())

    private fun usable(caps: NetworkCapabilities?) = caps != null &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    private fun connectedNow() = usable(connectivity.getNetworkCapabilities(connectivity.activeNetwork))

    val online = callbackFlow {
        // Callbacks carry the state to use: asking ConnectivityManager from inside one can still
        // answer with the network just lost, so "offline" never showed and no search resumed.
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var current: Network? = null
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                current = network
                trySend(usable(caps))
            }
            override fun onLost(network: Network) {
                if (network == current) { current = null; trySend(false) }
            }
        }
        trySend(connectedNow())
        connectivity.registerDefaultNetworkCallback(callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    // Seeded with the present state, so no screen flashes "offline" before the first callback.
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), connectedNow())

    private val debouncedQuery = query.debounce(300).map(String::trim).distinctUntilChanged()
    val remoteResults = combine(debouncedQuery, online, retry) { text, connected, _ -> text to connected }
        .flatMapLatest { (text, connected) ->
            flow {
                if (text.isBlank() || !connected) { emit(OnlineResults()); return@flow }
                val isbn = isbnQuery(text)
                // One or two letters always exceed the site's 3000-album cap, after seconds of waiting.
                if (isbn == null && text.length < MIN_ONLINE_QUERY) { emit(OnlineResults(tooBroad = true)); return@flow }
                emit(OnlineResults(loading = true))
                val started = System.nanoTime()
                var comics = BedethequeResults()
                var comicsFailed = false
                try {
                    // Partial results (series before titles before author) show while the rest loads.
                    client.search(text).collect { page ->
                        comics = page
                        if (page.albums.isNotEmpty()) emit(OnlineResults(albums = page.albums, loading = true))
                    }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) {
                    timber.log.Timber.tag("BDtheque").w(error, "Search failed")
                    comicsFailed = true
                }
                // Open Library covers what bedetheque.com does not know (novels, other languages).
                val albums = when {
                    comics.albums.isNotEmpty() -> comics.albums
                    comics.tooBroad -> emptyList()
                    else -> books(text, isbn)
                }.distinctBy { it.bedethequeUrl }
                timber.log.Timber.tag("Discovery").d("Search \"%s\": %d results (bedetheque %d, failed %b, too broad %b) in %d ms",
                    text, albums.size, comics.albums.size, comicsFailed, comics.tooBroad, (System.nanoTime() - started) / 1_000_000)
                emit(OnlineResults(albums = albums, tooBroad = comics.tooBroad && albums.isEmpty(),
                    failed = comicsFailed && albums.isEmpty()))
                if (isbn != null && isbn != lastAutomaticIsbn && query.value.trim() == text) {
                    onlineTab.value = true
                    albums.firstOrNull()?.let { lastAutomaticIsbn = isbn; selectAlbum(it) }
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), OnlineResults())
    val localResults = combine(books, debouncedQuery) { library, text ->
        val words = normalized(text).split(' ').filter(String::isNotBlank)
        if (words.isEmpty()) emptyList() else library.asSequence().filter { book ->
            val haystack = normalized(listOfNotNull(book.title, book.customName, book.displayName,
                book.author, book.writer, book.penciller, book.seriesName).joinToString(" "))
            !book.isDeleted && words.all { it in haystack }
        }.take(100).toList()
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** The language editions are ranked by: the app's, as the user set it (else the device's). */
    private val appLanguage: String
        get() = getApplication<Application>().resources.configuration.locales[0]?.language?.takeIf(String::isNotBlank) ?: "fr"

    /** The online hits, one entry per album with its other editions (see [groupEditions]). */
    internal val searchGroups = combine(ownership, remoteResults) { index, results ->
        groupEditions(results.albums.map { OwnedAlbum(it, index.matchingBook(it)) }, appLanguage)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GroupedResults())

    /**
     * [series]' volumes missing from the library, live against it (a book added or removed
     * updates the answer). Collecting starts the bedetheque.com check once connected.
     */
    internal fun seriesCompletion(series: String): Flow<SeriesCompletion> {
        val key = seriesKey(series)
        // The check starts once connected (at once, or when the network comes back). Collecting
        // `online` here also keeps its network callback alive while the collection is shown.
        val connected = online.onEach { if (it) checkSeries(series) }
        val stored = catalogs.map { checks -> storedCheck(checks, key, series) { it is Catalog.Loaded } }
        return combine(stored.distinctUntilChanged(), ownership, connected, restored) { catalog, index, isOnline, ready ->
            when (catalog) {
                // Until the stored checks are read, "never checked" may not be true yet.
                null -> if (!ready || isOnline) SeriesCompletion.Pending else SeriesCompletion.Offline
                Catalog.Loading -> SeriesCompletion.Pending
                Catalog.Failed -> SeriesCompletion.Failed
                is Catalog.Loaded -> catalog.albums
                    ?.let { seriesGaps(it, index.ownedTomes(key, it), YearMonth.now(), omnibus = key in index.omnibusSeries) }
                    ?.let { SeriesCompletion.Known(it, catalog.checkedAt, offline = !isOnline) } ?: SeriesCompletion.Unknown
            }
        }.distinctUntilChanged()
    }

    /**
     * Fetches [series]' album list unless it is fresh or on its way; [retry] also redoes a
     * failure. A stale list stays shown while it is refreshed, and stays if the refresh fails.
     */
    internal fun checkSeries(series: String, retry: Boolean = false) {
        viewModelScope.launch { refreshSeries(series, retry) }
    }

    /** [checkSeries], returning once the list is fetched (or was fresh, or failed). */
    private suspend fun refreshSeries(series: String, retry: Boolean = false) {
        restored.first { it }
        val key = seriesKey(series).ifBlank { return }
        // Main-thread only (viewModelScope): the check and the claim below cannot interleave.
        val current = catalogs.value[key]
        val start = key !in refreshing && when (current) {
            null -> true
            Catalog.Loading -> false
            Catalog.Failed -> retry
            is Catalog.Loaded -> System.currentTimeMillis() - current.checkedAt > CATALOG_FRESH_MS
        }
        if (!start) return
        refreshing += key
        if (current !is Catalog.Loaded) catalogs.update { it + (key to Catalog.Loading) }
        val result = try { Catalog.Loaded(client.seriesAlbums(series), System.currentTimeMillis()) }
            catch (cancelled: CancellationException) { refreshing -= key; catalogs.update { if (it[key] == Catalog.Loading) it - key else it }; throw cancelled }
            catch (error: Exception) {
                timber.log.Timber.tag("BDtheque").w(error, "Series check failed: %s", series)
                null
            }
        catalogs.update { map ->
            when {
                result != null -> map + (key to result)
                map[key] is Catalog.Loaded -> map // Keep the last answer rather than lose it offline.
                else -> map + (key to Catalog.Failed)
            }
        }
        refreshing -= key
        if (result != null) saveRequests.tryEmit(Unit)
    }

    /**
     * The volumes missing across the library, from the series checked so far. Collecting it
     * also starts the scan of unchecked or stale series once connected (see [scanLibrary]).
     */
    internal val libraryGaps: StateFlow<LibraryGaps> = combine(ownership, catalogs, online, scanning) { index, map, isOnline, busy ->
        val today = YearMonth.now()
        var checked = 0
        var oldest = Long.MAX_VALUE
        val bySeries = index.comicSeriesNames.mapNotNull { (key, name) ->
            val catalog = storedCheck(map, key, name) { it is Catalog.Loaded } as? Catalog.Loaded ?: return@mapNotNull null
            checked++
            oldest = minOf(oldest, catalog.checkedAt)
            val gaps = catalog.albums?.let { seriesGaps(it, index.ownedTomes(key, it), today, key in index.omnibusSeries) }
            gaps?.gaps?.takeIf { it.isNotEmpty() }?.map { LibraryGap(name, it) }
        }
        // Two library spellings can resolve to one site series: list its volumes once.
        val all = homeGapOrder(bySeries.flatten().distinctBy { it.gap.album.bedethequeUrl })
        LibraryGaps(all.take(MAX_HOME_GAPS), all.size, bySeries.size, checked, index.comicSeriesNames.size,
            if (checked == 0) 0 else oldest, offline = !isOnline, scanning = busy)
    }.flowOn(Dispatchers.Default).onStart { startLibraryScan() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryGaps())

    /**
     * Checks, one after the other, every comic series of the library whose list is missing or
     * stale — while connected; a lost connection pauses it until the network comes back.
     * Sequential and spaced by the client, so a big library takes a few minutes, once a week.
     */
    private fun startLibraryScan() {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            restored.first { it }
            combine(online, ownership.map { it.comicSeriesNames }.distinctUntilChanged()) { connected, names -> connected to names }
                .collectLatest { (connected, names) ->
                    if (!connected || names.isEmpty()) return@collectLatest
                    val now = System.currentTimeMillis()
                    val due = names.filter { (key, _) ->
                        when (val current = catalogs.value[key]) {
                            null -> true
                            is Catalog.Loaded -> now - current.checkedAt > CATALOG_FRESH_MS
                            else -> false
                        }
                    }.values
                    if (due.isEmpty()) return@collectLatest
                    scanning.value = true
                    try { due.forEach { refreshSeries(it) } } finally { scanning.value = false }
                }
        }
    }

    /** Best effort: an Open Library failure leaves the bedetheque.com outcome to speak. */
    private suspend fun books(text: String, isbn: String?): List<ComicAlbum> = try {
        if (isbn != null) listOfNotNull(openLibraryClient.searchByIsbn(isbn)?.toAlbum())
        else openLibraryClient.search(text).map { it.toAlbum() }
    } catch (cancelled: CancellationException) { throw cancelled }
    catch (error: Exception) {
        timber.log.Timber.tag("OpenLibrary").w(error, "Search failed")
        emptyList()
    }

    fun updateBooks(value: List<RecentFileItem>) { books.value = value }
    fun toggleWishlist(album: ComicAlbum) {
        if (wishlistBusy.value) return
        val id = BedethequeParser.albumId(album.bedethequeUrl) ?: album.bedethequeUrl
        val exists = wishlist.value.any { it.id == id }
        wishlistBusy.value = true
        viewModelScope.launch {
            try {
                wishlistFailed.value = false
                if (exists) wishlistDao.remove(id) else wishlistDao.add(WishlistEntity.fromAlbum(album))
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { wishlistFailed.value = true }
            finally { wishlistBusy.value = false }
        }
    }
    fun removeWishlist(item: WishlistEntity) {
        viewModelScope.launch {
            try { wishlistDao.remove(item.id) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { wishlistFailed.value = true }
        }
    }
    fun openWishlistItem(item: WishlistEntity) {
        detailJob?.cancel()
        detailLoading.value = false
        detailFailed.value = false
        seriesAlbums.value = emptyList()
        selectedAlbum.value = item.toAlbum()
    }
    fun retrySearch() { retry.value++ }
    fun scannedIsbn(isbn: String) {
        lastAutomaticIsbn = null
        showScanner.value = false
        onlineTab.value = true
        query.value = isbn
        retrySearch()
    }
    fun selectAlbum(hit: ComicAlbum) {
        detailJob?.cancel()
        selectedAlbum.value = hit
        seriesAlbums.value = emptyList()
        detailFailed.value = false
        // An Open Library result already carries everything there is to show.
        if (hit.bedethequeUrl.startsWith(OPEN_LIBRARY_SCHEME)) return
        detailJob = viewModelScope.launch {
            detailLoading.value = true
            try {
                val album = client.album(hit.bedethequeUrl)
                selectedAlbum.value = album
                if (album.seriesUrl.isNotBlank()) {
                    // The series page only fills genre/summary; the album stands without it.
                    val series = try { client.series(album.seriesUrl) }
                        catch (cancelled: CancellationException) { throw cancelled }
                        catch (_: Exception) { null }
                    if (series != null) selectedAlbum.value = album.copy(
                        genre = album.genre.ifBlank { series.genre },
                        summary = album.summary.ifBlank { series.summary },
                    )
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                timber.log.Timber.tag("BDtheque").w(error, "Album failed")
                detailFailed.value = true
            }
            finally { detailLoading.value = false }
        }
    }
    fun loadSeries() {
        val album = selectedAlbum.value ?: return
        if (album.seriesUrl.isBlank()) return
        detailJob?.cancel()
        detailJob = viewModelScope.launch {
            detailLoading.value = true
            detailFailed.value = false
            try {
                seriesAlbums.value = client.albums(client.series(album.seriesUrl).albumsUrl)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { detailFailed.value = true }
            finally { detailLoading.value = false }
        }
    }
    fun dismissDetail() { detailJob?.cancel(); selectedAlbum.value = null }
    fun open(action: String) {
        showWishlist.value = action == "wishlist"
        showScanner.value = action == "scan"
    }
}

data class OnlineResults(
    val albums: List<ComicAlbum> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false,
    /** Too many matches to list ("Précisez votre recherche"): the user should type more. */
    val tooBroad: Boolean = false,
)

private const val MIN_ONLINE_QUERY = 3
/** A series list younger than this is not fetched again (the client's page cache lasts as long). */
private const val CATALOG_FRESH_MS = 7 * 24 * 60 * 60 * 1000L
private const val MAX_HOME_GAPS = 60

private sealed interface Catalog {
    data object Loading : Catalog
    data object Failed : Catalog
    /** [albums] is null when bedetheque.com has no series of that name; [checkedAt] in epoch ms. */
    data class Loaded(val albums: List<ComicAlbum>?, val checkedAt: Long) : Catalog
}

/** A library series compared with its bedetheque.com album list. */
internal sealed interface SeriesCompletion {
    /** Being checked. */
    data object Pending : SeriesCompletion
    /** Never checked, for want of a connection: it starts when one comes. */
    data object Offline : SeriesCompletion
    data object Failed : SeriesCompletion
    /** Not on bedetheque.com, or no numbered volume of it in the library to compare with. */
    data object Unknown : SeriesCompletion
    /**
     * [checkedAt]: when the list was fetched (epoch ms). [offline]: no connection now, so the
     * answer is that of the last check and the screen says so.
     */
    data class Known(val gaps: SeriesGaps, val checkedAt: Long = 0, val offline: Boolean = false) : SeriesCompletion
}

/** A volume missing from a series of the library, named for a list that mixes series. */
internal data class LibraryGap(val series: String, val gap: SeriesGap)

/**
 * The home row's order: by release date, the latest first. The volumes not out yet thus lead,
 * followed by the new releases, then the older gaps; undated volumes close the row.
 */
internal fun homeGapOrder(gaps: List<LibraryGap>): List<LibraryGap> =
    gaps.sortedWith(compareByDescending<LibraryGap> { albumMonth(it.gap.album.date) }.thenBy { it.series })

/**
 * The volumes missing across the library's comic series, as far as they have been checked:
 * [checked] of [total] series. [oldestCheck] (epoch ms, 0 when none) dates the answer when
 * [offline]; [scanning] while unchecked series are being looked up.
 */
internal data class LibraryGaps(
    /** The first missing volumes; [count] in all. */
    val gaps: List<LibraryGap> = emptyList(),
    val count: Int = 0,
    val seriesWithGaps: Int = 0,
    val checked: Int = 0,
    val total: Int = 0,
    val oldestCheck: Long = 0,
    val offline: Boolean = false,
    val scanning: Boolean = false,
)

internal fun normalized(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase()
