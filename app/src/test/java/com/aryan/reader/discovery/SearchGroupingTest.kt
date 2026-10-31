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

class SearchGroupingTest {
    private var id = 0
    private fun hit(series: String, tome: String, title: String, owned: Boolean = false): OwnedAlbum {
        val url = "https://www.bedetheque.com/BD-Test-${++id}.html"
        val local = if (owned) RecentFileItem("b$id", "content://x/$id", FileType.CBZ, "x.cbz", 1) else null
        return OwnedAlbum(ComicAlbum(url, title, series, tome), local)
    }

    @Test fun languageComesFromTheSeriesLabel() {
        assertEquals("fr", editionLanguage(ComicAlbum("u", series = "Murena")))
        assertEquals("pt", editionLanguage(ComicAlbum("u", series = "Murena (en portugais)")))
        assertEquals("la", editionLanguage(ComicAlbum("u", series = "Murena (en latin)")))
        assertEquals("nl", editionLanguage(ComicAlbum("u", series = "Blake et Mortimer (en néerlandais)")))
        assertEquals("en", editionLanguage(ComicAlbum("u", series = "Tintin (The Adventures of)")))
        assertEquals(OTHER_LANGUAGE, editionLanguage(ComicAlbum("u", series = "Astérix (en langues régionales)")))
        assertEquals("fr", editionLanguage(ComicAlbum("u", series = "Murena (Le Soir)")))
        assertNull(editionLanguage(ComicAlbum("${OPEN_LIBRARY_SCHEME}OL1M")))
    }

    @Test fun unmarkedTranslationsAreGuessedFromTheirWords() {
        // Seen on the tablet: an Italian edition with only its publisher in parentheses.
        assertEquals("it", editionLanguage(ComicAlbum("u", "Il mistero della grande piramide (tomo 1)",
            "Blake e Mortimer (Alessandro Editore)")))
        assertEquals("fr", editionLanguage(ComicAlbum("u", "Le Secret de l'Espadon", "Blake et Mortimer")))
        assertEquals("fr", editionLanguage(ComicAlbum("u", "Il était une fois", "Contes")))
        assertEquals("fr", editionLanguage(ComicAlbum("u", "La Marque jaune", "Blake et Mortimer")))
        assertNull(guessedLanguage("The Yellow M"))
    }

    @Test fun theMainNumberedRunComesBeforeMiscellanyAndProvidesTheCover() {
        val divers = listOf(hit("Blake et Mortimer (Divers)", "TT", "Olrik"),
            hit("Blake et Mortimer (Divers)", "1996/08", "L'Affaire Francis Blake - Blake et Mortimer"))
        val club = hit("Blake et Mortimer (France Loisirs)", "#1", "Le Secret de l'Espadon")
        val main = listOf(hit("Blake et Mortimer (Les Aventures de)", "#1", "Le Secret de l'Espadon"),
            hit("Blake et Mortimer (Les Aventures de)", "#2", "Le Mystère de la Grande Pyramide"))
        val result = groupEditions(divers + club + main, "fr")
        assertEquals(main + divers, result.preferred.map { it.main })
        assertEquals(listOf(main[0], club), result.preferred.first().editions)
    }

    @Test fun aSeriesLabelTakesTheLanguageOfMostOfItsAlbums() {
        val label = "Blake e Mortimer (Alessandro Editore)"
        val italian = listOf(hit(label, "#1", "Il mistero della grande piramide (tomo 1)"),
            hit(label, "#3", "Il Marchio Giallo"), hit(label, "#7", "La Trappola Diabolica"),
            hit(label, "#8", "S.O.S. Meteore"), hit(label, "#14", "La macchinazione Voronov"))
        val french = hit("Blake et Mortimer", "#8", "S.O.S. Météores")
        val result = groupEditions(italian + french, "fr")
        assertEquals(listOf(french), result.preferred.map { it.main })
        assertEquals(italian, result.others.map { it.main })
    }

    @Test fun baseSeriesDropsEditionQualifiersButKeepsArticles() {
        assertEquals("murena", baseSeries("Murena (Le Soir)"))
        assertEquals("murena", baseSeries("Murena (en portugais)"))
        assertEquals("tintin", baseSeries("Tintin (The Adventures of)"))
        assertEquals("les nombrils", baseSeries("Nombrils (Les)"))
    }

    @Test fun printingsOfOneAlbumAreOneGroupShowingTheOwnedCopy() {
        val first = hit("Murena", "#1", "La pourpre et l'or")
        val soir = hit("Murena (Le Soir)", "#1Livre I", "La pourpre et l'or", owned = true)
        val second = hit("Murena", "#2", "De sable et de sang")
        val result = groupEditions(listOf(first, second, soir), "fr")
        assertEquals(2, result.preferred.size)
        val group = result.preferred.first()
        assertEquals(soir, group.main)
        assertEquals(listOf(soir, first), group.editions)
        assertNotNull(group.owned)
    }

    @Test fun omnibusCodesAndSpecialsStayApart() {
        val result = groupEditions(listOf(hit("Murena", "INT", "L'Intégrale"),
            hit("Murena", "INT1", "L'Intégrale - Premier cycle"), hit("Murena", "HS", "Artbook")), "fr")
        assertEquals(3, result.size)
    }

    @Test fun appLanguageFirstThenFrenchThenOthersApart() {
        val english = hit("Blake et Mortimer (en anglais)", "#1", "The Secret of the Swordfish")
        val french = hit("Blake et Mortimer", "#1", "Le Secret de l'Espadon")
        val spanish = hit("Blake et Mortimer (en espagnol)", "#1", "El secreto del Espadón")
        val inFrench = groupEditions(listOf(english, spanish, french), "fr")
        assertEquals(listOf(french), inFrench.preferred.map { it.main })
        assertEquals(listOf(english, spanish), inFrench.others.map { it.main })
        val inEnglish = groupEditions(listOf(spanish, french, english), "en")
        assertEquals(listOf(english, french), inEnglish.preferred.map { it.main })
        assertEquals(listOf(spanish), inEnglish.others.map { it.main })
    }
}
