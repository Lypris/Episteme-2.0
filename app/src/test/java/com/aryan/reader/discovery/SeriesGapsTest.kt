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

import org.junit.Assert.*
import org.junit.Test
import java.time.YearMonth

class SeriesGapsTest {
    private val today = YearMonth.of(2026, 10)
    private fun album(tome: String, date: String = "", title: String = "T$tome") =
        ComicAlbum("https://www.bedetheque.com/BD-Test-Tome-$tome-${tome.hashCode().toUInt()}.html", title, "Test", tome, date = date)

    @Test fun datesAndNumbersOfTheSeriesList() {
        assertEquals(YearMonth.of(2018, 5), albumMonth("05/2018"))
        assertEquals(YearMonth.of(2011, 10), albumMonth("10/2011 · parution 06/10/2011"))
        assertNull(albumMonth(""))
        assertNull(albumMonth("13/2020"))
        assertEquals(7, mainNumber("7"))
        assertEquals(2, mainNumber("2'"))
        assertNull(mainNumber("HS01"))
        assertNull(mainNumber("INT01"))
        assertNull(mainNumber("32Pub"))
        assertNull(mainNumber(""))
    }

    @Test fun aRecentVolumeAfterTheLastOwnedIsNew() {
        // Alix Senator on 2026-10-19: tomes 1-16 on the device, tome 17 out in April.
        val albums = (1..16).map { album("$it", "09/2015") } + album("17", "04/2026") +
            listOf(album("HS01", "08/2023"), album("INT01", "10/2015"))
        val gaps = requireNotNull(seriesGaps(albums, (1..16).map(Int::toString).toSet(), today))
        assertEquals(listOf("17"), gaps.gaps.map { it.album.tome })
        assertEquals(GapKind.NEW, gaps.gaps.single().kind)
        assertEquals(16, gaps.owned)
        assertEquals(17, gaps.total)
    }

    @Test fun olderAbsentVolumesAreMissingAndFutureOnesUpcoming() {
        // Blacksad: only tome 7 on the device.
        val blacksad = (1..6).map { album("$it", "11/2000") } + album("7", "11/2023") + album("HS0", "01/2010")
        val gaps = requireNotNull(seriesGaps(blacksad, setOf("7"), today))
        assertEquals((1..6).map(Int::toString), gaps.gaps.map { it.album.tome })
        assertTrue(gaps.gaps.all { it.kind == GapKind.MISSING })
        assertEquals(1 to 7, gaps.owned to gaps.total)
        val upcoming = seriesGaps(listOf(album("1", "01/2020"), album("2"), album("3", "12/2026")), setOf("1"), today)
        assertEquals(listOf(GapKind.MISSING, GapKind.UPCOMING), upcoming!!.gaps.map { it.kind })
    }

    @Test fun tomesBeforeTheFirstOwnedAreHeldByAnOwnedOmnibus() {
        // Lady S. on bedetheque.com: tomes 1-17; the device has Intégrales 1-3 and tomes 14-17.
        val albums = (1..17).map { album("$it", "11/2015") } + album("INT01", "11/2018")
        val owned = (14..17).map(Int::toString).toSet()
        val withOmnibus = requireNotNull(seriesGaps(albums, owned, today, omnibus = true))
        assertTrue(withOmnibus.gaps.isEmpty())
        assertEquals(17 to 17, withOmnibus.owned to withOmnibus.total)
        // Without one, tomes 1-13 are missing; and a gap after the first owned tome stays one.
        assertEquals(13, seriesGaps(albums, owned, today)!!.gaps.size)
        assertEquals(listOf("15"), seriesGaps(albums, setOf("14", "16", "17"), today, omnibus = true)!!.gaps.map { it.album.tome })
    }

    @Test fun variantsAndEditionsOfOneNumberCountOnce() {
        val albums = listOf(album("1"), album("2"), album("2'"), album("3"))
        val gaps = requireNotNull(seriesGaps(albums, setOf("1", "2'"), today))
        assertEquals(listOf("3"), gaps.gaps.map { it.album.tome })
        assertEquals(2 to 3, gaps.owned to gaps.total)
    }

    @Test fun nothingIsSuggestedWithoutAnOwnedNumberedVolume() {
        val albums = listOf(album("1"), album("2"))
        assertNull(seriesGaps(albums, emptySet(), today))
        assertNull(seriesGaps(albums, setOf("hs"), today))
        assertNull(seriesGaps(albums, setOf("9"), today)) // the library's numbering matches nothing listed
        assertEquals(0, seriesGaps(albums, setOf("1", "2"), today)!!.gaps.size)
    }

    @Test fun libraryNamesMatchTheSitesLabels() {
        assertTrue(sameSeries("Les Nombrils", "Nombrils (Les)"))
        assertTrue(sameSeries("Affaires D'État - Extrême Droite", "Affaires d'État - Extrême droite"))
        assertTrue(sameSeries("Blake et Mortimer (Les Aventures de)", "Blake et Mortimer (Les Aventures de)"))
        assertTrue(sameSeries("Les Aventures de Blake et Mortimer", "Blake et Mortimer (Les Aventures de)"))
        assertTrue(sameSeries("Aphrodite (Bruneau/Baiguera)", "Aphrodite (Bruneau/Baiguera)"))
        assertFalse(sameSeries("Alix Senator", "Alix Senator (en espagnol)"))
        assertFalse(sameSeries("Aphrodite", "Aphrodite (Bruneau/Baiguera)"))
        assertFalse(sameSeries("Alix", "Alix Senator"))
        assertFalse(sameSeries(" ", ""))
        assertEquals(listOf("Nombrils"), seriesLookupTerms("Les Nombrils"))
        assertEquals(listOf("Agence"), seriesLookupTerms("L'Agence"))
        assertEquals(listOf("Leonard"), seriesLookupTerms("Leonard"))
        assertEquals(listOf("Alix Senator"), seriesLookupTerms("Alix Senator"))
        assertEquals(listOf("Buck Danny - L'Intégrale", "Buck Danny"), seriesLookupTerms("Buck Danny - L'Intégrale"))
        assertEquals(listOf("Aphrodite (Bruneau/Baiguera)", "Aphrodite"), seriesLookupTerms("Aphrodite (Bruneau/Baiguera)"))
    }

    // Label lists are the site's /ajax/series answers (2026-10-19) for the library's names.
    @Test fun aCheckSavedUnderTheOldKeyOfAMidNameArticleIsStillUsed() {
        val name = "Triangle Secret (Le) - Rectificando"
        val checks = mutableMapOf("triangle secret le rectificando" to "old answer")
        val usable = { value: String -> value != "failed" }
        assertEquals("old answer", storedCheck(checks, seriesKey(name), name, usable))
        // A failed new check keeps the old answer; a new answer replaces it.
        checks[seriesKey(name)] = "failed"
        assertEquals("old answer", storedCheck(checks, seriesKey(name), name, usable))
        checks[seriesKey(name)] = "new answer"
        assertEquals("new answer", storedCheck(checks, seriesKey(name), name, usable))
        assertNull(storedCheck(emptyMap<String, String>(), seriesKey(name), name, usable))
    }

    @Test fun aSeriesIsChosenOnlyWhenOneLabelNamesIt() {
        val blacksad = listOf("Blacksad", "Blacksad (en allemand)", "Blacksad (en anglais, Dark Horse)")
        assertEquals("Blacksad", matchSeries("Blacksad", blacksad))
        val tueur = listOf("Tueur !", "Tueur (Le)", "Tueur (Le) - Affaires d'État", "Tueurs (Les)")
        assertEquals("Tueur (Le) - Affaires d'État", matchSeries("Le tueur - Affaires d'état", tueur))
        assertEquals("Tueur (Le)", matchSeries("Le Tueur", tueur))
        val buckDanny = listOf("Buck Danny", "Buck Danny « Classic » (Les Aventures de)", "Buck Danny (L'intégrale)")
        assertEquals("Buck Danny (L'intégrale)", matchSeries("Buck Danny - L'Intégrale", buckDanny))
        assertEquals("Grande Épopée de Picsou (La) - Intégrale Don Rosa", matchSeries(
            "La grande Épopée de Picsou - Intégrale Don Rosa", listOf("Grande Épopée de Picsou (La) - Intégrale Don Rosa")))
        assertEquals("Kaplan & Masson (Une aventure de)", matchSeries("Kaplan & Masson (Une aventure de)",
            listOf("Kaplan & Masson (Une aventure de)")))
        // No label is "Typhon" or "Blake et Mortimer" alone: the library's name is ambiguous there.
        assertNull(matchSeries("Typhon", listOf("Typhon (Arédit)", "Typhon (Bruneau/Santagati)", "Typhons")))
        assertNull(matchSeries("Blake et Mortimer", listOf("Blake et Mortimer (Divers)", "Blake et Mortimer (France Loisirs)")))
        assertNull(matchSeries("Tsar Bomba", listOf("Tsar Bomba - Les paradoxes d'Andreï Sakharov")))
        assertNull(matchSeries("", blacksad))
    }

    @Test fun theHomeRowRunsFromTheFurthestReleaseBackToTheOldest() {
        fun gap(series: String, date: String, kind: GapKind) = LibraryGap(series, SeriesGap(album("1", date, series), kind))
        val row = homeGapOrder(listOf(
            gap("Undated", "", GapKind.MISSING),
            gap("Old", "11/2000", GapKind.MISSING),
            gap("New", "09/2026", GapKind.NEW),
            gap("Next month", "11/2026", GapKind.UPCOMING),
            gap("Less old", "03/2015", GapKind.MISSING),
            gap("Next year", "01/2027", GapKind.UPCOMING),
            gap("Also new", "09/2026", GapKind.NEW),
        ))
        assertEquals(listOf("Next year", "Next month", "Also new", "New", "Less old", "Old", "Undated"), row.map { it.series })
    }

    @Test fun seriesAlbumListCarriesReleaseDates() {
        val html = requireNotNull(javaClass.getResource("/bedetheque/albums_asterix.html")).readText()
        val albums = BedethequeParser.albums(html, "https://www.bedetheque.com/albums-59-BD-Asterix.html")
        assertEquals("07/1961", albums.first { it.tome == "1" }.date)
        assertEquals("04/1980", albums.first { it.tome == "25" }.date)
        assertTrue(albums.count { albumMonth(it.date) != null } >= 40)
    }
}
