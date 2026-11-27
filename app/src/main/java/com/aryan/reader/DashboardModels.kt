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
package com.aryan.reader

import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.data.hasReadingPositionForSync
import com.aryan.reader.discovery.ComicOwnershipIndex
import com.aryan.reader.discovery.isOmnibus
import com.aryan.reader.discovery.seriesOf
import com.aryan.reader.shared.SharedFileCapabilities
import com.aryan.reader.shared.readingStatusProgress

/** The progress deciding a book's reading status: 0 for a comic only glanced at. */
internal fun RecentFileItem.statusProgress(): Float = readingStatusProgress(type, progressPercentage)

/** A comic is started from 7%; any other book as soon as it holds a reading position. */
internal fun RecentFileItem.isStartedReading(): Boolean =
    if (type in SharedFileCapabilities.comicArchiveTypes) statusProgress() > 0f else hasReadingPositionForSync()

/** The two lines under a home page cover. */
internal data class DashboardCaption(val title: String, val subtitle: String)

/**
 * A comic of a series reads "Series" then "T3 · Album title", so that the volumes of one series can be
 * told apart; any other book reads its title then its author.
 */
internal fun dashboardCaption(book: RecentFileItem): DashboardCaption {
    val custom = book.customName?.takeIf(String::isNotBlank)
    val fromName = ComicOwnershipIndex.filename(book)
    val series = seriesOf(book)
    if (custom == null && series != null && book.type in SharedFileCapabilities.comicArchiveTypes) {
        val number = book.seriesIndex?.takeIf { it > 0.0 && it < 1000.0 }
            ?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }
        val tome = when {
            isOmnibus(book, series) -> listOfNotNull("INT", number).joinToString(" ")
            number != null -> "T$number"
            else -> fromName?.tome?.let { if (it.all(Char::isDigit)) "T$it" else it }
        }
        // An unparsed title is the file name again: leave it out.
        val album = fromName?.title ?: book.title?.takeIf {
            it.isNotBlank() && it != book.displayName && it != book.displayName.substringBeforeLast('.') &&
                !it.equals(series, ignoreCase = true)
        }
        return DashboardCaption(series, listOfNotNull(tome, album?.takeIf(String::isNotBlank)).joinToString(" · "))
    }
    // A book without metadata is often titled by its whole file name: drop the extension.
    val title = custom ?: book.title?.takeIf { it.isNotBlank() && it != book.displayName }
        ?: book.displayName.substringBeforeLast('.')
    return DashboardCaption(title, (book.author ?: book.writer).orEmpty())
}

data class DashboardBooks(
    val continuing: List<RecentFileItem> = emptyList(),
    val suggested: List<RecentFileItem> = emptyList(),
    val added: List<RecentFileItem> = emptyList(),
)

internal fun dashboardBooks(
    books: List<RecentFileItem>,
    addedAt: Map<String, Long>,
): DashboardBooks {
    val available = books.filter { !it.isDeleted && it.isAvailable }
    val read = available.filter { it.isStartedReading() }
        .sortedByDescending { maxOf(it.readingPositionModifiedTimestamp, it.timestamp) }
    val continuing = read.filter { (it.progressPercentage ?: 0f) < 100f }.take(12)
    fun authors(book: RecentFileItem) = listOfNotNull(book.author, book.writer, book.penciller)
        .flatMap { it.split(';') }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
    val authorCounts = read.flatMap(::authors).groupingBy { it }.eachCount()
    val recentAuthors = read.take(5).flatMap(::authors).toSet()
    val seriesCounts = read.mapNotNull { it.seriesName?.lowercase()?.takeIf(String::isNotBlank) }
        .groupingBy { it }.eachCount()
    val tagCounts = read.flatMap { it.tags }.groupingBy { it.id }.eachCount()
    val suggested = available.asSequence()
        .filter { !it.isStartedReading() }
        .map { book ->
            val score = authors(book).sumOf { (authorCounts[it] ?: 0).coerceAtMost(10) + if (it in recentAuthors) 12 else 0 } +
                (seriesCounts[book.seriesName?.lowercase()] ?: 0).coerceAtMost(10) * 3 +
                book.tags.sumOf { (tagCounts[it.id] ?: 0).coerceAtMost(5) }
            book to score
        }
        .filter { it.second > 0 }
        .sortedWith(compareByDescending<Pair<RecentFileItem, Int>> { it.second }
            .thenBy { it.first.seriesIndex ?: Double.MAX_VALUE }.thenBy { it.first.bookId })
        .take(12).map { it.first }.toList()
    return DashboardBooks(
        continuing, suggested,
        available.sortedByDescending { addedAt[it.bookId] ?: it.timestamp }.take(18),
    )
}

