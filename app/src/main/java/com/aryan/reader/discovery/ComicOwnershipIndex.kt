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

import com.aryan.reader.FileType
import com.aryan.reader.data.RecentFileItem
import java.net.URLDecoder
import java.text.Normalizer
import java.util.Locale

// These run several times per book over the whole library (at startup, and again whenever a page
// turn re-emits it), and compiling a Unicode class costs far more than matching a short name.
private val combiningMarks = Regex("\\p{M}+")
private val nonAlphanumerics = Regex("[^\\p{L}\\p{N}]+")
private val whitespaceRun = Regex("\\s+")
private val tomePrefix = Regex("^t\\s*(?=[0-9])")
private val reprintSuffix = Regex("(?<=[0-9])r(19|20)[0-9]{2}$")
private val numberedTome = Regex("^([0-9]+)([a-z]*|[']*)$")
private val letteredTome = Regex("[a-z]+[0-9]*[a-z]*")
private val digitRun = Regex("[0-9]+")
private val omnibusCode = Regex("^INT\\s*([0-9]+)$", RegexOption.IGNORE_CASE)
private val comicExtension = Regex("\\.(cbz|cbr|cb7|cbt)$", RegexOption.IGNORE_CASE)
private val trailingParentheses = Regex("(\\s+\\([^()]*\\))+$")
private val omnibusName = Regex("\\bint[ée]grale?s?\\b|\\bINT\\s*T?\\d", RegexOption.IGNORE_CASE)

internal fun normalizedSeries(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(combiningMarks, "").lowercase(Locale.ROOT)
    .replace(nonAlphanumerics, " ").trim()

/**
 * The key of a series name: [normalizedSeries], with a trailing article moved to the front so
 * "Nombrils (Les)" (bedetheque.com) and "Les Nombrils" (a library) are one series, as are
 * "Tueur (Le) - Affaires d'État" and "Le Tueur - Affaires d'État". Other parentheses name another
 * series and stay: "Buck Danny (L'intégrale)".
 */
internal fun seriesKey(value: String): String = normalizedSeries(
    movedArticle.matchEntire(value.trim())?.let { "${it.groupValues[2]} ${it.groupValues[1]} ${it.groupValues[3]}" } ?: value
)

private val movedArticle = Regex("^(.+?)\\s*\\((les|la|le|l['’])\\)(\\s+-\\s+.+)?$", RegexOption.IGNORE_CASE)

internal fun normalizedTome(value: String): String? {
    val code = value.trim().lowercase(Locale.ROOT).removePrefix("#")
        .replace(tomePrefix, "").replace(whitespaceRun, "")
        // "3R2024": tome 3, reprinted in 2024.
        .replace(reprintSuffix, "")
    val match = numberedTome.matchEntire(code)
    if (match != null) {
        val number = match.groupValues[1].toIntOrNull() ?: return null
        return number.toString() + match.groupValues[2]
    }
    return code.takeIf { it.matches(letteredTome) }
        ?.replace(digitRun) { it.value.trimStart('0').ifEmpty { "0" } }
}

internal data class ComicKey(val series: String, val tome: String)
internal data class ComicTitle(val series: String, val title: String)
internal data class TitledBook(val series: String, val title: String, val book: RecentFileItem)
internal data class FilenameComic(val series: String, val tome: String, val title: String)
internal data class SeriesOwnership(val owned: Int = 0, val total: Int = 0)
internal data class OwnedAlbum(val album: ComicAlbum, val localBook: RecentFileItem?)

internal class ComicOwnershipIndex private constructor(
    private val byKey: Map<ComicKey, List<RecentFileItem>>,
    private val titles: Map<String, String>,
    /** [seriesKey]s of which an omnibus ("Intégrale 2") is in the library. */
    val omnibusSeries: Set<String> = emptySet(),
    /** [seriesKey] → the commonest spelling of each comic series in the library. */
    val comicSeriesNames: Map<String, String> = emptyMap(),
    /** Comics without a volume number, by series and title: all their file names tell. */
    private val byTitle: Map<ComicTitle, RecentFileItem> = emptyMap(),
    /** Numbered comics that have a title, by tome code. */
    private val titled: Map<String, List<TitledBook>> = emptyMap(),
) {
    val ownedSeries: Map<String, Set<String>> = byKey.keys.groupBy { it.series }
        .mapValues { (_, keys) -> keys.mapTo(mutableSetOf()) { it.tome } }

    /**
     * The tome codes held of the series [series] (a [seriesKey]) whose site list is [albums]:
     * [ownedSeries], plus the albums recognised by their title — unnumbered files, the same volume
     * under another spelling of the series ([variant]), and a title that appears once in the list
     * but is numbered differently in the library ("Les reportages de Lefranc").
     */
    fun ownedTomes(series: String, albums: List<ComicAlbum>): Set<String> {
        val titles = albums.map { normalizedSeries(it.title) }
        val once = titles.groupingBy { it }.eachCount().filterValues { it == 1 }.keys
        val held = titled.values.asSequence().flatten().filter { it.series == series }.map { it.title }.toSet()
        return ownedSeries[series].orEmpty() + albums.filterIndexed { i, album ->
            ComicTitle(series, titles[i]) in byTitle || variant(album, series) != null ||
                (titles[i].length >= MIN_TITLE && titles[i] in once && titles[i] in held)
        }.mapNotNull { normalizedTome(it.tome) }
    }

    fun matchingBook(album: ComicAlbum): RecentFileItem? = numberedBook(album)
        ?: byTitle[ComicTitle(seriesKey(album.series), normalizedSeries(album.title))]
        ?: variant(album, seriesKey(album.series))

    /**
     * The library's copy of [album] filed under a near name of [series] ("Michel Vaillant - Saison 2"
     * for "Michel Vaillant - Nouvelle saison"): same first words, same number and same title.
     */
    private fun variant(album: ComicAlbum, series: String): RecentFileItem? {
        val title = normalizedSeries(album.title)
        if (title.length < MIN_TITLE) return null
        val family = family(series)
        return titled[normalizedTome(album.tome)]?.firstOrNull {
            family(it.series) == family && (it.title == title || it.title.startsWith("$title "))
        }?.book
    }

    private fun numberedBook(album: ComicAlbum): RecentFileItem? {
        val key = key(album.series, album.tome) ?: return null
        val candidates = byKey[key].orEmpty()
        // HS/TL/Pub can identify several different books within one series.
        if (key.tome.all(Char::isLetter)) {
            val title = normalizedSeries(album.title)
            return candidates.firstOrNull { title.isNotEmpty() && titles[it.bookId] == title }
        }
        return candidates.firstOrNull()
    }

    fun isOwned(album: ComicAlbum): Boolean = matchingBook(album) != null

    fun summary(albums: List<ComicAlbum>): SeriesOwnership {
        val volumes = albums.mapNotNull { album -> key(album.series, album.tome)?.let { it to album } }
            .groupBy({ it.first }, { it.second })
        return SeriesOwnership(volumes.count { (_, editions) -> editions.any(::isOwned) }, volumes.size)
    }

    companion object {
        private val comicTypes = setOf(FileType.CBZ, FileType.CBR, FileType.CB7, FileType.CBT)
        /** A shorter title ("X", "HS") says too little to identify an album. */
        private const val MIN_TITLE = 4

        private fun family(series: String): List<String> =
            series.split(' ').dropWhile { it in setOf("le", "la", "les", "l") }.take(2)

        private val fullName = Regex("^(.+?)\\s+-\\s+(T?[0-9]+[A-Za-z]*|HS[0-9]*|TL[0-9]*|INT\\s*[0-9]*|Pub)\\s+-\\s+(.+)$", RegexOption.IGNORE_CASE)
        private val shortName = Regex("^(T[0-9]+[A-Za-z]*|HS[0-9]*|TL[0-9]*|INT\\s*[0-9]*|Pub)\\s+-\\s+(.+)$", RegexOption.IGNORE_CASE)
        // "Series - Tome 2", "Series - T02", "Series Tome 2 - Title", "Series - INT T01": the volume is
        // announced by a word, so that "Fahrenheit 451" stays a title. Trailing "(…)" are cut first.
        private val volumeName = Regex(
            "^(.+?)(?:\\s+-\\s+|\\s+(?=tome\\b))(tome\\s*|t(?=[0-9])|int\\s*t?\\s*)([0-9]+)(?:\\s+-\\s+(.+))?$",
            RegexOption.IGNORE_CASE,
        )
        private val omnibusNumber = Regex("\\bint[ée]grale?\\s*(?:n[°o]\\s*)?([0-9]+)\\b", RegexOption.IGNORE_CASE)
        val Empty = ComicOwnershipIndex(emptyMap(), emptyMap())

        private fun key(series: String, tome: String): ComicKey? {
            val name = seriesKey(series).takeIf(String::isNotBlank) ?: return null
            return normalizedTome(tome)?.let { ComicKey(name, it) }
        }

        /**
         * bedetheque.com's code of an omnibus: "INT2" for "Intégrale 2" or "INT02", "INT" when
         * unnumbered ("Murena - INT - L'Intégrale").
         */
        private fun omnibusTome(book: RecentFileItem, fallback: FilenameComic?): String {
            val number = listOfNotNull(book.title, book.displayName, fallback?.title).firstNotNullOfOrNull {
                omnibusNumber.find(it)?.groupValues?.get(1)
            } ?: fallback?.tome?.let { omnibusCode.matchEntire(it)?.groupValues?.get(1) }
            return "INT" + number.orEmpty()
        }

        private fun bareName(book: RecentFileItem): String =
            book.displayName.replace(comicExtension, "")

        internal fun filename(book: RecentFileItem): FilenameComic? {
            if (book.type !in comicTypes) return null
            val name = bareName(book)
            fullName.matchEntire(name)?.let {
                return FilenameComic(it.groupValues[1], it.groupValues[2], cleanTitle(it.groupValues[3]))
            }
            volumeName.matchEntire(cleanTitle(name))?.let {
                val omnibus = it.groupValues[2].startsWith("int", ignoreCase = true)
                val tome = if (omnibus) "INT" + it.groupValues[3] else it.groupValues[3]
                return FilenameComic(it.groupValues[1], tome, it.groupValues[4])
            }
            val short = shortName.matchEntire(name) ?: return null
            val path = runCatching { URLDecoder.decode(book.uriString.orEmpty().replace("+", "%2B"), "UTF-8") }.getOrNull()
                ?: return null
            val folder = path.substringBeforeLast('/', "").substringAfterLast('/').substringAfterLast(':')
            if (normalizedSeries(folder) in setOf("", "bd", "books", "comics", "hors serie", "integrales")) return null
            return FilenameComic(folder, short.groupValues[1], cleanTitle(short.groupValues[2]))
        }

        private fun cleanTitle(value: String): String = value.replace(trailingParentheses, "").trim()

        /**
         * The series and title(s) a comic without a number goes by: "Series - Title (…)", also
         * "Series - Collection 6 - Title"; with a series in its metadata, that series and its title.
         */
        private fun titleKeys(book: RecentFileItem): List<ComicTitle> {
            if (book.type !in comicTypes) return emptyList()
            val parts = cleanTitle(bareName(book)).split(" - ").map(String::trim)
            val metadataSeries = book.seriesName?.takeIf(String::isNotBlank)
            val series = seriesKey(metadataSeries ?: parts.first()).takeIf(String::isNotBlank) ?: return emptyList()
            val titles = buildList {
                if (parts.size > 1) {
                    add(parts.drop(1).joinToString(" "))
                    add(parts.last())
                }
                if (metadataSeries != null) book.title?.takeIf { it != book.displayName }?.let(::add)
            }
            return titles.map(::normalizedSeries).filter(String::isNotBlank).distinct().map { ComicTitle(series, it) }
        }

        fun build(books: List<RecentFileItem>): ComicOwnershipIndex {
            val index = mutableMapOf<ComicKey, MutableList<RecentFileItem>>()
            val titles = mutableMapOf<String, String>()
            val omnibus = mutableSetOf<String>()
            val spellings = mutableMapOf<String, MutableMap<String, Int>>()
            val named = mutableMapOf<ComicTitle, RecentFileItem>()
            val titled = mutableMapOf<String, MutableList<TitledBook>>()
            books.asSequence().filter { !it.isDeleted && it.isAvailable && !it.uriString.isNullOrBlank() }
                .sortedWith(compareByDescending<RecentFileItem> { it.readingPositionModifiedTimestamp }.thenBy { it.bookId })
                .forEach { book ->
                    val fallback = filename(book)
                    // A numbered book is only ever matched by its number: an equal title proves nothing.
                    val numbered = !book.seriesNumber.isNullOrBlank() || book.seriesIndex != null || fallback != null
                    if (!numbered) titleKeys(book).forEach { named.putIfAbsent(it, book) }
                    val series = book.seriesName?.takeIf(String::isNotBlank) ?: fallback?.series ?: return@forEach
                    if (book.type in comicTypes) seriesKey(series).takeIf(String::isNotBlank)?.let { key ->
                        spellings.getOrPut(key) { mutableMapOf() }.merge(series.trim(), 1, Int::plus)
                    }
                    val title = book.title?.takeIf { it.isNotBlank() && it != book.displayName }
                        ?: fallback?.title.orEmpty()
                    // "Lady S - T01 - Intégrale 1" holds tomes 1-4: it is not tome 1, but INT1.
                    if (isOmnibus(book, series)) {
                        omnibus += seriesKey(series)
                        val key = key(series, omnibusTome(book, fallback)) ?: return@forEach
                        index.getOrPut(key) { mutableListOf() }.add(book)
                        titles[book.bookId] = normalizedSeries(title)
                        return@forEach
                    }
                    val number = book.seriesNumber?.takeIf(String::isNotBlank)
                        ?: fallback?.takeIf { seriesKey(it.series) == seriesKey(series) }?.tome
                        ?: book.seriesIndex?.takeIf { it.isFinite() && it >= 0 && it < 1000 && it % 1.0 == 0.0 }?.toInt()?.toString()
                        ?: run {
                            // The metadata names another series than the file ("Michel Vaillant" for
                            // "Michel Vaillant - Saison 2 - T01"): the number is the file's series' own.
                            val tome = fallback?.let { normalizedTome(it.tome) } ?: return@forEach
                            titled.getOrPut(tome) { mutableListOf() }
                                .add(TitledBook(seriesKey(fallback.series), normalizedSeries(fallback.title), book))
                            return@forEach
                        }
                    val key = key(series, number) ?: return@forEach
                    index.getOrPut(key) { mutableListOf() }.add(book)
                    titles[book.bookId] = normalizedSeries(title)
                    // The file name's title too: metadata may carry a longer or a different one.
                    if (book.type in comicTypes) listOf(title, fallback?.title.orEmpty()).map(::normalizedSeries)
                        .filter(String::isNotBlank).distinct().forEach {
                            titled.getOrPut(key.tome) { mutableListOf() }.add(TitledBook(key.series, it, book))
                        }
                }
            val names = spellings.mapValues { (_, counts) -> counts.maxBy { it.value }.key }
            return ComicOwnershipIndex(index, titles, omnibus, names, named, titled)
        }
    }
}

/**
 * An omnibus of [series] ("Intégrale 1", "INT T01"), whose number counts omnibuses, not tomes.
 * A series that is itself an omnibus edition ("Buck Danny (L'intégrale)") numbers its own
 * volumes, so its books are not.
 */
internal fun isOmnibus(book: RecentFileItem, series: String): Boolean {
    if (omnibusName.containsMatchIn(series)) return false
    return listOfNotNull(book.title, book.displayName).any { omnibusName.containsMatchIn(it) }
}
