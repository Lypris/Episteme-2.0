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

import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.shared.SharedFileCapabilities
import java.net.URLDecoder

private val omnibusInName = Regex("\\bint(?:[ée]grale?)?\\s*(?:n[°o]\\s*)?t?([0-9]+)", RegexOption.IGNORE_CASE)
private val tomeCode = Regex("^([0-9]+)([a-z']*)$")

/**
 * The comic that follows [current] in its series: the lowest higher volume number on the device,
 * so a missing tome is stepped over. Intégrales only follow intégrales; specials (HS, ≥ 1000) and
 * books without a number have no successor. Of several editions of that volume, the one stored next
 * to [current] wins.
 */
internal fun nextAlbum(current: RecentFileItem, library: List<RecentFileItem>): RecentFileItem? {
    if (current.type !in SharedFileCapabilities.comicArchiveTypes) return null
    val seriesName = seriesOf(current) ?: return null
    val series = seriesKey(seriesName).takeIf(String::isNotBlank) ?: return null
    val omnibus = isOmnibus(current, seriesName)
    val number = volumeNumber(current, omnibus) ?: return null

    val later = library.mapNotNull { book ->
        if (book.bookId == current.bookId || book.isDeleted || !book.isAvailable || book.uriString.isNullOrBlank()) return@mapNotNull null
        if (book.type !in SharedFileCapabilities.comicArchiveTypes) return@mapNotNull null
        val name = seriesOf(book) ?: return@mapNotNull null
        if (seriesKey(name) != series || isOmnibus(book, name) != omnibus) return@mapNotNull null
        val volume = volumeNumber(book, omnibus) ?: return@mapNotNull null
        if (volume > number) book to volume else null
    }
    val nextNumber = later.minOfOrNull { it.second } ?: return null
    val folder = parentPath(current)
    return later.filter { it.second == nextNumber }.map { it.first }.sortedWith(
        compareByDescending<RecentFileItem> { parentPath(it) == folder }
            .thenByDescending { it.sourceFolderUri == current.sourceFolderUri }
            .thenByDescending { it.type == current.type }
            .thenBy { it.bookId }
    ).first()
}

private fun volumeNumber(book: RecentFileItem, omnibus: Boolean): Double? {
    book.seriesIndex?.let { return it.takeIf { index -> index >= 0.0 && index < 1000.0 } }
    if (omnibus) {
        return listOfNotNull(book.title, book.displayName)
            .firstNotNullOfOrNull { omnibusInName.find(it)?.groupValues?.get(1) }?.toDoubleOrNull()
    }
    ComicOwnershipIndex.filename(book)?.tome?.let(::normalizedTome)?.let { code ->
        val match = tomeCode.matchEntire(code) ?: return null
        // "3bis" sits between 3 and 4.
        return match.groupValues[1].toDouble() + if (match.groupValues[2].isEmpty()) 0.0 else 0.5
    }
    return book.seriesNumber?.trim()?.toDoubleOrNull()?.takeIf { it >= 0.0 && it < 1000.0 }
}

private fun parentPath(book: RecentFileItem): String {
    val uri = book.uriString.orEmpty()
    val path = runCatching { URLDecoder.decode(uri.replace("+", "%2B"), "UTF-8") }.getOrDefault(uri)
    return path.substringBeforeLast('/', "")
}
