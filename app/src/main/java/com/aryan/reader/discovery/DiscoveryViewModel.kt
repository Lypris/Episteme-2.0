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
import kotlinx.coroutines.channels.awaitClose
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
    // Normalized series name → its bedetheque.com album list, fetched once per series and session.
    private val catalogs = MutableStateFlow<Map<String, Catalog>>(emptyMap())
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

    internal val ownedSearchAlbums = combine(ownership, remoteResults) { index, results ->
        results.albums.map { OwnedAlbum(it, index.matchingBook(it)) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * [series]' volumes missing from the library, live against it (a book added or removed
     * updates the answer). Collecting starts the bedetheque.com check once connected.
     */
    internal fun seriesCompletion(series: String): Flow<SeriesCompletion> {
        val key = normalizedSeries(series)
        // The check starts once connected (at once, or when the network comes back). Collecting
        // `online` here also keeps its network callback alive while the collection is shown.
        val connected = online.onEach { if (it) checkSeries(series) }
        return combine(catalogs.map { it[key] }.distinctUntilChanged(), ownership, connected) { catalog, index, isOnline ->
            when (catalog) {
                null -> if (isOnline) SeriesCompletion.Pending else SeriesCompletion.Offline
                Catalog.Loading -> SeriesCompletion.Pending
                Catalog.Failed -> SeriesCompletion.Failed
                is Catalog.Loaded -> catalog.albums
                    ?.let { seriesGaps(it, index.ownedSeries[key].orEmpty(), YearMonth.now(), omnibus = key in index.omnibusSeries) }
                    ?.let { SeriesCompletion.Known(it) } ?: SeriesCompletion.Unknown
            }
        }.distinctUntilChanged()
    }

    /** Fetches [series]' album list unless it is known or on its way; [retry] also redoes a failure. */
    internal fun checkSeries(series: String, retry: Boolean = false) {
        val key = normalizedSeries(series).ifBlank { return }
        var start = false
        catalogs.update { map ->
            val current = map[key]
            start = current == null || (retry && current == Catalog.Failed)
            if (start) map + (key to Catalog.Loading) else map
        }
        if (!start) return
        viewModelScope.launch {
            val result = try { Catalog.Loaded(client.seriesAlbums(series)) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) {
                    timber.log.Timber.tag("BDtheque").w(error, "Series check failed: %s", series)
                    Catalog.Failed
                }
            catalogs.update { it + (key to result) }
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

private sealed interface Catalog {
    data object Loading : Catalog
    data object Failed : Catalog
    /** [albums] is null when bedetheque.com has no series of that name. */
    data class Loaded(val albums: List<ComicAlbum>?) : Catalog
}

/** A library series compared with its bedetheque.com album list. */
internal sealed interface SeriesCompletion {
    /** Being checked. */
    data object Pending : SeriesCompletion
    /** Not checked yet, for want of a connection: it starts when one comes. */
    data object Offline : SeriesCompletion
    data object Failed : SeriesCompletion
    /** Not on bedetheque.com, or no numbered volume of it in the library to compare with. */
    data object Unknown : SeriesCompletion
    data class Known(val gaps: SeriesGaps) : SeriesCompletion
}

internal fun normalized(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase()
