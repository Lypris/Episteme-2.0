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
import com.aryan.reader.Shelf
import com.aryan.reader.ShelfType
import com.aryan.reader.data.RecentFileItem
import org.junit.Assert.*
import org.junit.Test

class ShelfSeriesTest {
    private fun book(series: String?, index: Double? = null, name: String = "$series $index.cbz", type: FileType = FileType.CBZ) =
        RecentFileItem(name, "content://library/Books/BD/$name", type, name, 1, seriesName = series, seriesIndex = index)
    private fun folder(vararg books: RecentFileItem) = Shelf("folder_x", "x", ShelfType.FOLDER, books.toList())

    @Test fun aFolderHoldingOneSeriesShowsItEvenWithASingleBook() {
        // Books/BD/Blacksad holds only tome 7.
        val series = shelfSeries(folder(book("Blacksad", 7.0)))
        assertEquals(listOf(ShelfSeries("Blacksad", comic = true, localGaps = emptyList())), series)
    }

    @Test fun aMixedFolderShowsItsSeriesOfTwoOrMoreBooksBiggestFirst() {
        val shelf = folder(
            *(1..5).map { book("Alpha - Premières Armes", it.toDouble()) }.toTypedArray(),
            *(1..18).map { book("Alpha", it.toDouble()) }.toTypedArray(),
            book("Coq-Sur-Mer 1933", 1.0),
        )
        assertEquals(listOf("Alpha", "Alpha - Premières Armes"), shelfSeries(shelf).map { it.name })
        // Loose single books of different series suggest nothing.
        assertTrue(shelfSeries(folder(book("Typhon", 1.0), book("Tsar Bomba", 1.0))).isEmpty())
    }

    @Test fun spellingsOfOneSeriesAreOneSectionUnderTheCommonestName() {
        val shelf = folder(book("Affaires d'État - Jihad", 1.0), book("Affaires d'État - Jihad", 2.0),
            book("Affaires D'État - Jihad", 3.0))
        assertEquals(listOf("Affaires d'État - Jihad"), shelfSeries(shelf).map { it.name })
    }

    @Test fun booksWithoutMetadataAreGroupedByTheirFileName() {
        val shelf = folder(book(null, name = "Alix Senator - T16 - L'Atlantide (Mangin) (Casterman).cbz"),
            book(null, name = "Alix Senator - T15 - Les Cercles des géants (Mangin) (Casterman).cbz"))
        assertEquals(listOf("Alix Senator"), shelfSeries(shelf).map { it.name })
    }

    @Test fun onlyFoldersAndSeriesShelvesSuggest() {
        val books = listOf(book("Gaston", 1.0), book("Gaston", 2.0))
        assertEquals(1, shelfSeries(Shelf("series_Gaston", "Gaston", ShelfType.SERIES, books)).size)
        assertTrue(shelfSeries(Shelf("manual", "Favourites", ShelfType.MANUAL, books)).isEmpty())
        assertTrue(shelfSeries(Shelf("tag", "Tag", ShelfType.TAG, books)).isEmpty())
    }

    @Test fun novelsGetOnlyTheGapsOfTheirOwnNumbering() {
        val shelf = folder(book("Fondation", 1.0, type = FileType.EPUB), book("Fondation", 2.0, type = FileType.EPUB),
            book("Fondation", 5.0, type = FileType.EPUB))
        assertEquals(listOf(ShelfSeries("Fondation", comic = false, localGaps = listOf(3, 4))), shelfSeries(shelf))
    }

    @Test fun localGapsIgnoreSpecialsFractionsAndASingleVolume() {
        assertEquals(listOf(3), localGaps(listOf(book("S", 2.0), book("S", 4.0), book("S", 1000.0), book("S", 2.5)), "S"))
        assertTrue(localGaps(listOf(book("S", 7.0)), "S").isEmpty())
        assertTrue(localGaps(listOf(book("S", null), book("S", null)), "S").isEmpty())
    }

    @Test fun omnibusesAreNotVolumesOfTheirSeries() {
        // The device's "Lady S.": Intégrales 1-3 stored as T01-T03, then tomes 14-17.
        val ladyS = (1..3).map { book("Lady S.", it.toDouble(), name = "Lady S - T0$it - Intégrale $it (Aymond, Hamme) (Dupuis).cbz") } +
            (14..17).map { book("Lady S.", it.toDouble(), name = "Lady S - T$it - Titre (Aymond) (Dupuis).cbz") }
        assertTrue(localGaps(ladyS, "Lady S.").isEmpty())
        assertEquals(listOf(ShelfSeries("Lady S.", comic = true, localGaps = emptyList())),
            shelfSeries(Shelf("series_Lady S.", "Lady S.", ShelfType.SERIES, ladyS)))
        val index = ComicOwnershipIndex.build(ladyS)
        // The intégrales are owned as the site's INT1-INT3, never as tomes 1-3.
        assertEquals(setOf("int1", "int2", "int3", "14", "15", "16", "17"), index.ownedSeries[normalizedSeries("Lady S.")])
        assertTrue(normalizedSeries("Lady S.") in index.omnibusSeries)
        val albums = (1..17).map { ComicAlbum("https://www.bedetheque.com/BD-Lady-S-$it.html", "T$it", "Lady S.", "$it") }
        val gaps = requireNotNull(seriesGaps(albums, index.ownedSeries.getValue("lady s"), java.time.YearMonth.of(2026, 10), omnibus = true))
        assertTrue(gaps.gaps.isEmpty())
    }

    @Test fun anOmnibusEditionSeriesNumbersItsOwnVolumes() {
        val integrale = book("Buck Danny (L'intégrale)", 2.0, name = "Buck Danny (L'intégrale) - T02 - 1948-1950.cbz")
        assertFalse(isOmnibus(integrale, "Buck Danny (L'intégrale)"))
        assertTrue(isOmnibus(book("Lady S.", 1.0, name = "Lady S - T01 - Intégrale 1.cbz"), "Lady S."))
        assertTrue(isOmnibus(book("Alix Senator", null, name = "Alix Senator - INT T01 - Le cycle des rapaces.cbz"), "Alix Senator"))
        assertFalse(isOmnibus(book("Alix Senator", 16.0, name = "Alix Senator - T16 - L'Atlantide.cbz"), "Alix Senator"))
    }
}
