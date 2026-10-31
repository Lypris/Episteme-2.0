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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.parser.Parser
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

class BedethequeClient(private val cacheDirectory: File) {
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS).followRedirects(false).build()
    private val json = Json { ignoreUnknownKeys = true }
    // Guards the caches and the request clock; network waits happen outside it, so opening an
    // album is not stuck behind a slow title search that is still downloading.
    private val mutex = Mutex()
    // A search can have its title and author requests out at once; the third slot keeps opening
    // an album from waiting on them.
    private val inFlight = Semaphore(3)
    private val memory = object : LinkedHashMap<String, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > 24
    }
    private var nextRequest = 0L

    /**
     * Series hits, then title hits, then — when the series hits are few — the albums of the
     * author the query names. Emits after each source so the quick series hits show while the
     * title search (seconds on the site's side) runs. Throws when nothing was found and a series,
     * title or ISBN request failed, so the screen offers a retry instead of "no results".
     */
    fun search(query: String): Flow<BedethequeResults> = flow {
        val hits = LinkedHashMap<String, ComicAlbum>()
        var tooBroad = false
        var failure: IOException? = null
        fun current() = BedethequeResults(hits.values.take(MAX_HITS), tooBroad = hits.isEmpty() && tooBroad)
        fun add(albums: List<ComicAlbum>) = albums.forEach { hits.putIfAbsent(it.bedethequeUrl, it) }
        suspend fun source(key: String, value: String) {
            val page = try { results("$key=${URLEncoder.encode(value, "UTF-8")}", value) } catch (error: IOException) {
                timber.log.Timber.tag("BDtheque").w(error, "Search $key failed")
                failure = failure ?: error
                return
            }
            add(page.albums)
            tooBroad = tooBroad || page.tooBroad
            if (page.albums.isNotEmpty()) emit(current())
        }
        val isbn = isbnQuery(query)
        if (isbn != null) source("RechISBN", isbn) else coroutineScope {
            source("RechSerie", query)
            // A name rarely matches a series, so few series hits suggest an author: look them up
            // alongside the title search, which takes seconds on the site's side anyway.
            val pendingAuthor = if (!tooBroad && hits.size < AUTHOR_LOOKUP_BELOW) async { authorAlbums(query) } else null
            // With that many series hits the title search (seconds on the site's side) adds noise.
            if (hits.size < TITLE_SEARCH_BELOW) source("RechTitre", query)
            pendingAuthor?.await()?.let(::add)
        }
        if (hits.isEmpty()) failure?.let { throw it }
        emit(current())
    }.flowOn(Dispatchers.IO)

    /** Best effort: the albums of the author [query] names, or null. */
    private suspend fun authorAlbums(query: String): List<ComicAlbum>? = try {
        author(query)?.let { results("RechIdAuteur=$it").albums }
    } catch (error: IOException) {
        timber.log.Timber.tag("BDtheque").w(error, "Author search failed")
        null
    }

    /** A search that matches a single album redirects straight to that album's page. */
    /** [query] ranks the rows of a long listing (see [BedethequeParser.search]). */
    private suspend fun results(parameters: String, query: String? = null): BedethequeResults =
        fetch("${BedethequeParser.BASE}/search/albums?$parameters") { html, url ->
            if (BedethequeParser.albumId(url) != null) BedethequeParser.album(html, url)?.let { BedethequeResults(listOf(it)) }
            else BedethequeParser.search(html, url, MAX_HITS, query)
        }

    /** The id of the one author the whole [query] names, or null (see [authorTerms], [bestAuthor]). */
    private suspend fun author(query: String): String? {
        for (term in authorTerms(query)) {
            bestAuthor(lookup("auteurs", term).map { it.id to it.label }, query)?.let { return it }
        }
        return null
    }

    /** An /ajax/ lookup answer: [{"id":"500","label":"Blacksad",…}]. */
    @Serializable private data class LookupHit(val id: String, val label: String)

    private suspend fun lookup(endpoint: String, term: String): List<LookupHit> =
        fetch("${BedethequeParser.BASE}/ajax/$endpoint?term=${URLEncoder.encode(term, "UTF-8")}") { body, _ ->
            if (body.isBlank()) emptyList() else runCatching { json.decodeFromString<List<LookupHit>>(body) }.getOrNull()
        }.map { it.copy(label = Parser.unescapeEntities(it.label, false)) } // "Kaplan &amp; Masson"

    /**
     * The albums of the series the library calls [name] ("Alix Senator", "Les Nombrils"), dated,
     * or null when bedetheque.com has no series of that name (see [matchSeries]).
     */
    suspend fun seriesAlbums(name: String): List<ComicAlbum>? {
        val id = seriesLookupTerms(name).firstNotNullOfOrNull { term ->
            val hits = lookup("series", term)
            matchSeries(name, hits.map { it.label })?.let { label -> hits.first { it.label == label }.id }
        } ?: return null
        // Any slug redirects to the series' own address, which names its album list.
        val series = series("${BedethequeParser.BASE}/serie-$id-BD-x.html")
        return albums(series.albumsUrl)
    }

    suspend fun album(url: String): ComicAlbum = fetch(url, BedethequeParser::album)
    suspend fun series(url: String): ComicSeries = fetch(url, BedethequeParser::series)
    suspend fun albums(url: String): List<ComicAlbum> = fetch(url) { html, finalUrl ->
        BedethequeParser.albums(html, finalUrl).takeIf { it.isNotEmpty() }
    }

    /**
     * Returns [parse] of the page at [url] — from cache when it still parses, else from the
     * network, following same-site redirects. A page [parse] rejects is never cached.
     */
    private suspend fun <T : Any> fetch(url: String, parse: (html: String, url: String) -> T?): T = withContext(Dispatchers.IO) {
        require(BedethequeParser.trustedUrl(url))
        mutex.withLock { cached(url) }?.let { (finalUrl, html) ->
            parse(html, finalUrl)?.let { return@withContext it }
            // Cached before a site change: drop it and ask again.
            mutex.withLock { forget(url); forget(finalUrl) }
        }
        var target = url
        repeat(MAX_REDIRECTS) {
            val page = request(target)
            val location = page.location ?: return@withContext (parse(page.body, target)
                ?: throw IOException("Unexpected BDtheque page")).also { mutex.withLock { store(target, page.body) } }
            if (!BedethequeParser.trustedUrl(location)) throw IOException("BDtheque redirect off-site")
            mutex.withLock { store(target, REDIRECT + location) }
            target = location
        }
        throw IOException("BDtheque redirect loop")
    }

    /** (final url, html) for [url], following cached redirects; null when not cached or stale. */
    private fun cached(url: String): Pair<String, String>? {
        var target = url
        repeat(MAX_REDIRECTS) {
            val text = memory[target] ?: cacheFile(target).takeIf {
                it.exists() && System.currentTimeMillis() - it.lastModified() < CACHE_MS
            }?.let { file -> runCatching { file.readText() }.getOrNull()?.also { remember(target, it) } } ?: return null
            if (!text.startsWith(REDIRECT)) return target to text
            target = text.removePrefix(REDIRECT)
        }
        return null
    }

    private fun store(url: String, text: String) {
        remember(url, text)
        runCatching {
            cacheDirectory.mkdirs()
            cacheFile(url).writeText(text)
            // Newest first, kept while under both caps: a series check stores four small pages,
            // a broad search one page of several MB.
            var kept = 0L
            cacheDirectory.listFiles()?.sortedByDescending { it.lastModified() }?.forEachIndexed { index, file ->
                kept += file.length()
                if (index >= CACHE_FILES || kept > CACHE_BYTES) file.delete()
            }
        }
    }

    // Large result pages (several MB for "tintin") stay on disk only.
    private fun remember(url: String, text: String) { if (text.length <= MEMORY_MAX_CHARS) memory[url] = text }
    private fun forget(url: String) { memory.remove(url); runCatching { cacheFile(url).delete() } }
    private fun cacheFile(url: String) = File(cacheDirectory,
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) } + ".html")

    private class Page(val body: String, val location: String?)

    /** At most two requests in flight, and their starts at least [REQUEST_SPACING_MS] apart. */
    private suspend fun request(url: String): Page = inFlight.withPermit {
        val wait = mutex.withLock {
            val now = System.nanoTime() / 1_000_000
            val start = maxOf(now, nextRequest)
            nextRequest = start + REQUEST_SPACING_MS
            start - now
        }
        if (wait > 0) delay(wait)
        currentCoroutineContext().ensureActive()
        // The site ignores the query (and serves the bare search form) without a same-site Referer.
        val request = Request.Builder().url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
            .header("Referer", "${BedethequeParser.BASE}/search").build()
        http.newCall(request).await { response ->
            val body = response.body?.string().orEmpty()
            // Every page loads Cloudflare's passive "/cdn-cgi/challenge-platform/" script, so
            // only a real interstitial counts: the cf-mitigated header or its cf-chl markup.
            if (response.header("cf-mitigated") == "challenge" || "cf-chl-" in body || "_cf_chl_opt" in body)
                throw IOException("BDtheque challenge")
            if (response.isRedirect) {
                val location = response.header("Location")?.let { response.request.url.resolve(it)?.toString() }
                return@await Page("", location ?: throw IOException("BDtheque redirect without location"))
            }
            if (!response.isSuccessful) throw IOException("BDtheque HTTP ${response.code} (${response.header("Server")})")
            // The /ajax/ endpoints answer JSON (or nothing at all when there is no match).
            if ("/ajax/" !in url && !body.contains("<html", ignoreCase = true)) throw IOException("BDtheque returned no page")
            Page(body, null)
        }
    }

    private companion object {
        // Room for every printing and translation of a series' albums: the search screen groups
        // them into one entry per album, so 100 rows were often 30 albums.
        const val MAX_HITS = 300
        const val TITLE_SEARCH_BELOW = 100
        const val AUTHOR_LOOKUP_BELOW = 20
        const val REQUEST_SPACING_MS = 400L
        const val MAX_REDIRECTS = 4
        const val CACHE_MS = 7 * 24 * 60 * 60 * 1000L
        const val CACHE_FILES = 400
        const val CACHE_BYTES = 48L * 1024 * 1024
        const val MEMORY_MAX_CHARS = 600_000
        const val REDIRECT = "<!--bdt-redirect:"
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    }
}

/**
 * Runs the call off-thread and cancels it with the coroutine, so a superseded search-as-you-type
 * query stops downloading instead of holding the client while a multi-MB page finishes.
 */
private suspend fun <T> Call.await(read: (Response) -> T): T = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { continuation.resumeWithException(e) }
        override fun onResponse(call: Call, response: Response) {
            val result = runCatching { response.use(read) }
            continuation.resumeWith(result)
        }
    })
}

/**
 * Author lookup terms for [query], three at most. The site's lookup is an accent-insensitive
 * prefix match on "Nom, Prénom", so what helps is the surname alone: the query as typed
 * ("davodeau", "van hamme"), its last two words ("jean van hamme"), then its last and first word
 * ("albert uderzo" → "uderzo", "uderzo albert" → "uderzo").
 */
internal fun authorTerms(query: String): List<String> {
    val words = BedethequeParser.words(query)
    if (words.isEmpty()) return emptyList()
    return listOfNotNull(
        words.joinToString(" "),
        words.takeLast(2).joinToString(" ").takeIf { words.size >= 3 },
        words.last(), words.first(),
    ).distinct().take(3)
}

/**
 * The id among (id, "Nom, Prénom") [candidates] that [query] names: every query word in the
 * name, and fewer other words than any other such name. Namesakes that tie ("uderzo": Albert,
 * Marcel, Sylvie — the site lists them alphabetically, not by fame) give no answer rather than a guess.
 */
internal fun bestAuthor(candidates: List<Pair<String, String>>, query: String): String? {
    val words = BedethequeParser.words(query)
    if (words.isEmpty()) return null
    val matches = candidates.mapNotNull { (id, label) ->
        val name = BedethequeParser.words(label)
        if (name.containsAll(words)) id to (name - words.toSet()).size else null
    }
    val fewest = matches.minOfOrNull { it.second } ?: return null
    return matches.singleOrNull { it.second == fewest }?.first
}

internal fun isbnQuery(text: String): String? {
    val compact = text.replace(Regex("[\\s-]"), "").uppercase()
    if (compact.matches(Regex("[0-9]{13}"))) return compact
    if (!compact.matches(Regex("[0-9]{9}[0-9X]"))) return null
    val base = "978" + compact.take(9)
    val sum = base.mapIndexed { index, c -> c.digitToInt() * if (index % 2 == 0) 1 else 3 }.sum()
    return base + ((10 - sum % 10) % 10)
}
