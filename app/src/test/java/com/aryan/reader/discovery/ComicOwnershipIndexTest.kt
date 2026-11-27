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
import org.junit.Assert.*
import org.junit.Test

class ComicOwnershipIndexTest {
    private fun book(series: String? = "Buck Danny", number: String? = "1",
        name: String = "book.cbz", id: String = name) = RecentFileItem(
        id, "content://library/Books/BD/Buck%20Danny/$name", FileType.CBZ, name, 1,
        seriesName = series, seriesNumber = number,
    )
    private fun album(series: String = "Buck Danny", number: String = "1", title: String = "Les japs attaquent") =
        ComicAlbum("https://www.bedetheque.com/BD-Test-1.html", title, series, number)

    @Test fun numericPrefixZerosAndAccentsMatch() {
        assertEquals("1", normalizedTome(" T01 "))
        assertEquals("1", normalizedTome("#001"))
        assertEquals(normalizedSeries("L’Épopée - de la BD"), normalizedSeries("l'epopee, de la bd"))
        val index = ComicOwnershipIndex.build(listOf(book("Astérix", "T01")))
        assertTrue(index.isOwned(album("ASTERIX", "1")))
        assertFalse(index.isOwned(album("Astérix", "2")))
        assertFalse(index.isOwned(album("Astérix (Les)", "1")))
    }

    @Test fun suffixesAndSpecialCodesDoNotCollapse() {
        val index = ComicOwnershipIndex.build(listOf(book(number = "032Pub")))
        assertTrue(index.isOwned(album(number = "32pub")))
        assertFalse(index.isOwned(album(number = "32")))
        assertEquals("tl", normalizedTome("TL"))
        assertEquals("hs", normalizedTome("HS"))
        assertEquals("pub", normalizedTome("Pub"))
        assertEquals("hs1a", normalizedTome("HS01A"))
        assertNull(normalizedTome("1-2"))
        assertNull(normalizedTome(""))
        assertNull(normalizedTome("1.5"))
        assertNotEquals(normalizedTome("2"), normalizedTome("2'"))
    }

    @Test fun filenameAndFolderFallbackAreStrict() {
        val full = book(null, null, "Buck Danny - T01 - Les Japs attaquent (Charlier, Hubinon) (Dupuis).cbz")
        assertTrue(ComicOwnershipIndex.build(listOf(full)).isOwned(album()))
        val short = book(null, null, "T02 - Les mystères de Midway.cbz")
        assertTrue(ComicOwnershipIndex.build(listOf(short)).isOwned(album(number = "2")))
        assertFalse(ComicOwnershipIndex.build(listOf(book(null, null, "Buck Danny 01.cbz"))).isOwned(album()))
    }

    @Test fun embeddedMetadataWinsOverFilenameAndIndex() {
        val local = book("Buck Danny Classic", "2", "Buck Danny - T01 - Title.cbz").copy(seriesIndex = 1.0)
        val index = ComicOwnershipIndex.build(listOf(local))
        assertFalse(index.isOwned(album()))
        assertFalse(index.isOwned(album("Buck Danny Classic", "1")))
        assertTrue(index.isOwned(album("Buck Danny Classic", "2")))
        assertFalse(ComicOwnershipIndex.build(listOf(book(number = "1-2").copy(seriesIndex = 1.0))).isOwned(album()))
    }

    @Test fun missingDeletedAndRemoteBooksCannotBeOpened() {
        for (local in listOf(book().copy(isDeleted = true), book().copy(isAvailable = false), book().copy(uriString = null))) {
            assertFalse(ComicOwnershipIndex.build(listOf(local)).isOwned(album()))
        }
    }

    @Test fun genericSpecialCodesRequireSameTitle() {
        val local = book(number = "HS", name = "Buck Danny - HS - Alerte nucléaire (Bergèse) (Dupuis).cbz")
        val index = ComicOwnershipIndex.build(listOf(local))
        assertTrue(index.isOwned(album(number = "HS", title = "Alerte nucléaire")))
        assertFalse(index.isOwned(album(number = "HS", title = "Pilotes de prototypes")))
    }

    @Test fun uniqueVolumesCountOnceAndLocalBookIsReturned() {
        val local = book(id = "first")
        val index = ComicOwnershipIndex.build(listOf(local, book(id = "second"), book(number = "2", id = "two")))
        assertEquals("first", index.matchingBook(album())?.bookId)
        assertEquals(setOf("1", "2"), index.ownedSeries["buck danny"])
        assertEquals(SeriesOwnership(2, 3), index.summary(listOf(album(), album(number = "01"),
            album(number = "2"), album(number = "3"))))
    }

    @Test fun unnumberedOmnibusFromFilenameMatchesTheSitesInt() {
        // The tablet's "Murena - INT - L'Intégrale", listed by bedetheque.com as Murena INT.
        val local = book(null, null, "Murena - INT - L'Intégrale (Dufaux, Delaby) (Dargaud).cbz")
            .copy(seriesName = "Murena")
        val index = ComicOwnershipIndex.build(listOf(local))
        assertTrue(index.isOwned(album("Murena", "INT", "L'Intégrale")))
        assertFalse(index.isOwned(album("Murena", "INT1", "L'Intégrale - Premier cycle")))
        assertFalse(index.isOwned(album("Murena", "1", "La pourpre et l'or")))
        assertTrue("murena" in index.omnibusSeries)
    }

    @Test fun numberedOmnibusIsItsOwnIntCodeAndNotATome() {
        val local = book("Lady S", "1", "Lady S - T01 - Intégrale 1 (Van Hamme) (Dupuis).cbz")
            .copy(title = "Intégrale 1")
        val index = ComicOwnershipIndex.build(listOf(local))
        assertTrue(index.isOwned(album("Lady S.", "INT1", "Intégrale 1")))
        assertFalse(index.isOwned(album("Lady S.", "1", "Na Zdorovie, Shaniouchka !")))
        assertEquals(setOf("int1"), index.ownedSeries["lady s"])
    }

    @Test fun trailingArticleAndReprintCodesMatch() {
        val index = ComicOwnershipIndex.build(listOf(book("Les Nombrils", "3")))
        assertTrue(index.isOwned(album("Nombrils (Les)", "3")))
        assertTrue(index.isOwned(album("Les Nombrils", "3R2024")))
        assertEquals("3", normalizedTome("#3R2024"))
        assertEquals(seriesKey("Les Nombrils"), seriesKey("Nombrils (Les)"))
        assertNotEquals(seriesKey("Buck Danny"), seriesKey("Buck Danny (L'intégrale)"))
    }

    @Test fun comicSeriesNamesUseTheCommonestSpelling() {
        val index = ComicOwnershipIndex.build(listOf(book("Affaires D'État", "1", id = "a"),
            book("Affaires d'État", "2", id = "b"), book("Affaires d'État", "3", id = "c")))
        assertEquals(mapOf("affaires d etat" to "Affaires d'État"), index.comicSeriesNames)
    }

    @Test fun volumeWordFileNamesWithoutATitleAreOwned() {
        // The tablet's second Berlin trilogy volume: no ComicInfo, listed as missing and "new".
        val second = book(null, null, "La Trilogie Berlinoise - Tome 2.cbz")
        val first = book("La trilogie berlinoise", "1", "La trilogie berlinoise - T01 - L'été de cristal.cbz")
        val index = ComicOwnershipIndex.build(listOf(first, second))
        assertTrue(index.isOwned(album("Trilogie berlinoise (La)", "2", "La pâle figure")))
        assertEquals(setOf("1", "2"), index.ownedSeries["la trilogie berlinoise"])
        for (name in listOf("Alpha - T3.cbz", "Alpha Tome 3.cbz", "Alpha - Tome 3 - Titre.cbz",
            "Alpha - T03 (Mythic) (Dargaud).cbz")) {
            assertTrue(name, ComicOwnershipIndex.build(listOf(book(null, null, name))).isOwned(album("Alpha", "3")))
        }
        // A bare number is still not a volume.
        assertFalse(ComicOwnershipIndex.build(listOf(book(null, null, "Fahrenheit 451.cbz"))).isOwned(album("Fahrenheit", "451")))
    }

    @Test fun numberedOmnibusNamesWithATomePrefixAreIntCodes() {
        val index = ComicOwnershipIndex.build(listOf(
            book(null, null, "Alix Senator - INT T01 - Le cycle des rapaces (N&B) (Casterman).cbz"),
            book(null, null, "Dan Cooper - INT T02 (Weinberg) (Le Lombard).cbz"),
        ))
        assertTrue(index.isOwned(album("Alix Senator", "INT1", "Le cycle des rapaces")))
        assertTrue(index.isOwned(album("Dan Cooper", "INT2", "Intégrale 2")))
        assertFalse(index.isOwned(album("Dan Cooper", "2", "Tome 2")))
    }

    @Test fun anUnnumberedAlbumIsOwnedByItsSeriesAndTitle() {
        val index = ComicOwnershipIndex.build(listOf(
            book(null, null, "La Sagesse des Mythes - Antigone (Auteur inconnu) (Ferry) (Glénat).cbz"),
            book(null, null, "James Bond - Casino Royale (Delcourt).cbz"),
        ))
        assertTrue(index.isOwned(album("Sagesse des Mythes (La)", "7", "Antigone")))
        assertTrue(index.isOwned(album("James Bond", "", "Casino Royale")))
        assertFalse(index.isOwned(album("James Bond", "2", "Vargr")))
        assertFalse(index.isOwned(album("Autre série", "1", "Antigone")))
        assertEquals(setOf("7"), index.ownedTomes("la sagesse des mythes",
            listOf(album("Sagesse des Mythes (La)", "7", "Antigone"), album("Sagesse des Mythes (La)", "8", "Apollon"))))
    }

    @Test fun aNumberedBookIsNotMatchedByItsTitleAlone() {
        val index = ComicOwnershipIndex.build(listOf(book(null, null, "Alpha - T01 - Retour.cbz")))
        assertFalse(index.isOwned(album("Alpha", "9", "Retour")))
    }

    @Test fun aMovedArticleIsTheSameSeriesInMetadataAndFileNames() {
        // The tablet's "Grandes batailles navales (Les)" metadata beside "Les Grandes …" file names.
        val navale = book("Grandes batailles navales (Les)", null, "Les Grandes Batailles Navales - T23 - Tchesmé.cbz")
        assertTrue(ComicOwnershipIndex.build(listOf(navale)).isOwned(album("Les grandes batailles navales", "23")))
        // The article can sit before a sub-series: one series, not two.
        val index = ComicOwnershipIndex.build(listOf(
            book("Le tueur - Affaires d'état", "1", id = "a"),
            book("Tueur (Le) - Affaires D'État", "5", id = "b"),
        ))
        assertEquals(setOf("1", "5"), index.ownedSeries[seriesKey("Le Tueur - Affaires d'État")])
        assertEquals(1, index.comicSeriesNames.size)
    }

    @Test fun theSameVolumeUnderAnotherSpellingOfTheSeriesIsOwned() {
        val index = ComicOwnershipIndex.build(listOf(
            book("Michel Vaillant - Saison 2", null,
                "Michel Vaillant - Saison 2 - T13 - Rédemption, la légende des 500 miles (Dupuis).cbz")
                .copy(seriesIndex = 13.0),
        ))
        assertTrue(index.isOwned(album("Michel Vaillant - Nouvelle saison", "13", "Rédemption")))
        // Another number, another title or another series stays missing.
        assertFalse(index.isOwned(album("Michel Vaillant - Nouvelle saison", "14", "Rédemption")))
        assertFalse(index.isOwned(album("Michel Vaillant - Nouvelle saison", "13", "Remparts")))
        assertFalse(index.isOwned(album("Michel Strogoff", "13", "Rédemption")))
    }

    @Test fun aFileNumberStillCountsForItsOwnSeriesWhenTheMetadataNamesAnother() {
        val index = ComicOwnershipIndex.build(listOf(
            book("Michel Vaillant", null, "Michel Vaillant - Saison 2 - T01 - Au nom du fils (Dupuis).cbz"),
        ))
        assertTrue(index.isOwned(album("Michel Vaillant - Nouvelle saison", "1", "Au nom du fils")))
        // It is not tome 1 of the original series.
        assertFalse(index.isOwned(album("Michel Vaillant", "1", "Le grand défi")))
    }

    @Test fun aTitleListedOnceIsOwnedWhateverItsNumberInTheLibrary() {
        val series = "Lefranc (Les voyages de/Les reportages de)"
        val index = ComicOwnershipIndex.build(listOf(
            book(series, null, "Les reportages de Lefranc - T09 - Versailles (Casterman).cbz").copy(seriesIndex = 9.0),
        ))
        val key = seriesKey(series)
        val once = listOf(album(series, "9", "La Rome antique"), album(series, "11", "Versailles"))
        assertEquals(setOf("9", "11"), index.ownedTomes(key, once))
        // A title the list gives twice says nothing about which one it is.
        val twice = listOf(album(series, "11", "Versailles"), album(series, "12", "Versailles"))
        assertEquals(setOf("9"), index.ownedTomes(key, twice))
    }

    @Test fun integralLegacySeriesIndexSupportedButFractionsAreNot() {
        assertTrue(ComicOwnershipIndex.build(listOf(book(number = null).copy(seriesIndex = 1.0))).isOwned(album()))
        assertFalse(ComicOwnershipIndex.build(listOf(book(number = null).copy(seriesIndex = 1.5))).isOwned(album()))
        val special = book(number = null, name = "Buck Danny - T32Pub - Title.cbz").copy(seriesIndex = 32.0)
        assertFalse(ComicOwnershipIndex.build(listOf(special)).isOwned(album(number = "32")))
        assertTrue(ComicOwnershipIndex.build(listOf(special)).isOwned(album(number = "32Pub")))
    }
}
