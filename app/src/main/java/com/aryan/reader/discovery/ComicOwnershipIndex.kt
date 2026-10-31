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

internal fun normalizedSeries(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
    .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

/**
 * The key of a series name: [normalizedSeries], with a trailing article moved to the front so
 * "Nombrils (Les)" (bedetheque.com) and "Les Nombrils" (a library) are one series. Other
 * parentheses name another series and stay: "Buck Danny (L'intégrale)".
 */
internal fun seriesKey(value: String): String = normalizedSeries(
    trailingArticle.matchEntire(value.trim())?.let { "${it.groupValues[2]} ${it.groupValues[1]}" } ?: value
)

private val trailingArticle = Regex("^(.+?)\\s*\\((les|la|le|l['’])\\)$", RegexOption.IGNORE_CASE)

internal fun normalizedTome(value: String): String? {
    val code = value.trim().lowercase(Locale.ROOT).removePrefix("#")
        .replace(Regex("^t\\s*(?=[0-9])"), "").replace(Regex("\\s+"), "")
        // "3R2024": tome 3, reprinted in 2024.
        .replace(Regex("(?<=[0-9])r(19|20)[0-9]{2}$"), "")
    val match = Regex("^([0-9]+)([a-z]*|[']*)$").matchEntire(code)
    if (match != null) {
        val number = match.groupValues[1].toIntOrNull() ?: return null
        return number.toString() + match.groupValues[2]
    }
    return code.takeIf { it.matches(Regex("[a-z]+[0-9]*[a-z]*")) }
        ?.replace(Regex("[0-9]+")) { it.value.trimStart('0').ifEmpty { "0" } }
}

internal data class ComicKey(val series: String, val tome: String)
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
) {
    val ownedSeries: Map<String, Set<String>> = byKey.keys.groupBy { it.series }
        .mapValues { (_, keys) -> keys.mapTo(mutableSetOf()) { it.tome } }

    fun matchingBook(album: ComicAlbum): RecentFileItem? {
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
        private val fullName = Regex("^(.+?)\\s+-\\s+(T?[0-9]+[A-Za-z]*|HS[0-9]*|TL[0-9]*|INT\\s*[0-9]*|Pub)\\s+-\\s+(.+)$", RegexOption.IGNORE_CASE)
        private val shortName = Regex("^(T[0-9]+[A-Za-z]*|HS[0-9]*|TL[0-9]*|INT\\s*[0-9]*|Pub)\\s+-\\s+(.+)$", RegexOption.IGNORE_CASE)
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
            } ?: fallback?.tome?.let { Regex("^INT\\s*([0-9]+)$", RegexOption.IGNORE_CASE).matchEntire(it)?.groupValues?.get(1) }
            return "INT" + number.orEmpty()
        }

        internal fun filename(book: RecentFileItem): FilenameComic? {
            if (book.type !in comicTypes) return null
            val name = book.displayName.replace(Regex("\\.(cbz|cbr|cb7|cbt)$", RegexOption.IGNORE_CASE), "")
            fullName.matchEntire(name)?.let {
                return FilenameComic(it.groupValues[1], it.groupValues[2], cleanTitle(it.groupValues[3]))
            }
            val short = shortName.matchEntire(name) ?: return null
            val path = runCatching { URLDecoder.decode(book.uriString.orEmpty().replace("+", "%2B"), "UTF-8") }.getOrNull()
                ?: return null
            val folder = path.substringBeforeLast('/', "").substringAfterLast('/').substringAfterLast(':')
            if (normalizedSeries(folder) in setOf("", "bd", "books", "comics", "hors serie", "integrales")) return null
            return FilenameComic(folder, short.groupValues[1], cleanTitle(short.groupValues[2]))
        }

        private fun cleanTitle(value: String): String = value.replace(Regex("(\\s+\\([^()]*\\))+$"), "").trim()

        fun build(books: List<RecentFileItem>): ComicOwnershipIndex {
            val index = mutableMapOf<ComicKey, MutableList<RecentFileItem>>()
            val titles = mutableMapOf<String, String>()
            val omnibus = mutableSetOf<String>()
            val spellings = mutableMapOf<String, MutableMap<String, Int>>()
            books.asSequence().filter { !it.isDeleted && it.isAvailable && !it.uriString.isNullOrBlank() }
                .sortedWith(compareByDescending<RecentFileItem> { it.readingPositionModifiedTimestamp }.thenBy { it.bookId })
                .forEach { book ->
                    val fallback = filename(book)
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
                        ?: fallback?.takeIf { normalizedSeries(it.series) == normalizedSeries(series) }?.tome
                        ?: book.seriesIndex?.takeIf { it.isFinite() && it >= 0 && it < 1000 && it % 1.0 == 0.0 }?.toInt()?.toString()
                        ?: return@forEach
                    val key = key(series, number) ?: return@forEach
                    index.getOrPut(key) { mutableListOf() }.add(book)
                    titles[book.bookId] = normalizedSeries(title)
                }
            val names = spellings.mapValues { (_, counts) -> counts.maxBy { it.value }.key }
            return ComicOwnershipIndex(index, titles, omnibus, names)
        }
    }
}

/**
 * An omnibus of [series] ("Intégrale 1", "INT T01"), whose number counts omnibuses, not tomes.
 * A series that is itself an omnibus edition ("Buck Danny (L'intégrale)") numbers its own
 * volumes, so its books are not.
 */
internal fun isOmnibus(book: RecentFileItem, series: String): Boolean {
    val omnibus = Regex("\\bint[ée]grale?s?\\b|\\bINT\\s*T?\\d", RegexOption.IGNORE_CASE)
    if (omnibus.containsMatchIn(series)) return false
    return listOfNotNull(book.title, book.displayName).any { omnibus.containsMatchIn(it) }
}
