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
package com.aryan.reader.comics.finish

import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.discovery.ComicOwnershipIndex
import com.aryan.reader.discovery.GapKind
import com.aryan.reader.discovery.SeriesGap
import com.aryan.reader.discovery.SeriesGaps
import com.aryan.reader.discovery.isOmnibus
import com.aryan.reader.discovery.mainNumber
import com.aryan.reader.discovery.normalizedTome
import com.aryan.reader.discovery.seriesOf

/**
 * The volume right after [current] when the library lacks it: the lowest gap of the series between
 * [current] and [next], the following volume owned. Volumes not yet published are left out, and so
 * are intégrales, which are numbered apart.
 */
internal fun missingFollowing(current: RecentFileItem, next: RecentFileItem?, gaps: SeriesGaps): SeriesGap? {
    val number = volume(current) ?: return null
    val nextNumber = next?.let { volume(it) ?: return null }
    return gaps.gaps.filter { it.kind != GapKind.UPCOMING }
        .mapNotNull { gap -> mainNumber(gap.album.tome)?.let { it to gap } }
        .filter { (tome, _) -> tome > number && (nextNumber == null || tome < nextNumber) }
        .minByOrNull { it.first }?.second
}

/** "T5 · Le Titre". */
internal fun missingLabel(gap: SeriesGap): String =
    listOf("T${gap.album.tome}", gap.album.title).filter(String::isNotBlank).joinToString(" · ")

private fun volume(book: RecentFileItem): Double? {
    val series = seriesOf(book) ?: return null
    if (isOmnibus(book, series)) return null
    book.seriesIndex?.let { return it.takeIf { index -> index >= 0.0 && index < 1000.0 } }
    return ComicOwnershipIndex.filename(book)?.tome?.let(::normalizedTome)?.let(::mainNumber)?.toDouble()
        ?: book.seriesNumber?.trim()?.toDoubleOrNull()?.takeIf { it >= 0.0 && it < 1000.0 }
}
