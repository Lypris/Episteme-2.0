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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aryan.reader.FileType
import com.aryan.reader.Shelf
import com.aryan.reader.ShelfType
import com.aryan.reader.data.RecentFileItem

/**
 * A series held by a shelf or folder. [comic] series are compared with bedetheque.com;
 * [localGaps] are the numbers missing between the lowest and highest volume on the device.
 */
internal data class ShelfSeries(val name: String, val comic: Boolean, val localGaps: List<Int>)

private val comicTypes = setOf(FileType.CBZ, FileType.CBR, FileType.CB7, FileType.CBT)
private const val MAX_SECTIONS = 3

/**
 * The series a collection shows suggestions for: a series shelf's own series; in a folder, those
 * with at least two books there, or the one series it holds ("Blacksad" with only its tome 7).
 * Loose single books of a mixed folder suggest nothing. Biggest first, three at most.
 */
internal fun shelfSeries(shelf: Shelf): List<ShelfSeries> {
    val books = when (shelf.type) {
        ShelfType.SERIES -> shelf.books
        ShelfType.FOLDER -> shelf.directBooks
        else -> return emptyList()
    }.filter { !it.isDeleted }
    val groups = books.mapNotNull { book -> seriesOf(book)?.let { it to book } }
        .groupBy({ normalizedSeries(it.first) }, { it })
        .filterKeys(String::isNotBlank)
    return groups.values
        .filter { group -> shelf.type == ShelfType.SERIES || groups.size == 1 || group.size >= 2 }
        .sortedByDescending { it.size }
        .take(MAX_SECTIONS)
        .map { group ->
            // "Affaires D'État" and "Affaires d'État" are one series: show the commonest spelling.
            val name = group.groupingBy { it.first }.eachCount().maxBy { it.value }.key
            ShelfSeries(name, group.any { (_, book) -> book.type in comicTypes }, localGaps(group.map { it.second }, name))
        }
}

internal fun seriesOf(book: RecentFileItem): String? = book.seriesName?.takeIf(String::isNotBlank)
    ?: ComicOwnershipIndex.filename(book)?.series

/**
 * Whole volume numbers missing between the lowest and highest owned. Specials (≥ 1000) and
 * omnibuses of [series] ([isOmnibus]: their number counts omnibuses) are not volumes here.
 */
internal fun localGaps(books: List<RecentFileItem>, series: String): List<Int> {
    val present = books.filterNot { isOmnibus(it, series) }.mapNotNull { book ->
        book.seriesIndex?.takeIf { it > 0.0 && it < 1000.0 && it % 1.0 == 0.0 }?.toInt()
    }.distinct().sorted()
    if (present.size < 2) return emptyList()
    return (present.first()..present.last()).filter { it !in present }
}

/** The completion of each [series] of a shelf; titled by series name when there are several. */
@Composable
internal fun ShelfSeriesSection(series: List<ShelfSeries>, model: DiscoveryViewModel, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        series.forEach { entry ->
            SeriesGapsSection(entry.name, model, comic = entry.comic, localGaps = entry.localGaps,
                showName = series.size > 1)
        }
    }
}
