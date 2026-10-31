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

// Fixtures are live bedetheque.com pages captured after the site's 2026 "bdt-*" redesign.
class BedethequeParserTest {
    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/bedetheque/$name.html")).readText()
    private val albumUrl = "https://www.bedetheque.com/BD-Asterix-Tome-25-Le-Grand-Fosse-100.html"
    private fun searchPage(list: String) = """<html><section class="bdt bdt-dense bdt-section bdt-resultats">
        <div class="bdt-section-head"><h2>Résultats</h2></div>$list</section></html>"""

    @Test fun seriesCaptionRecoversUnescapedQuotesInLiveAttributes() {
        val html = """<h1><span class="bdt-ah-type">Série :</span> <a href="/serie-101-BD-Buck-Danny.html">Buck Danny</a></h1>
            <ul class="bdt-sh-couvs"><li>
            <a class="bdt-img" href="/BD-Buck-Danny-Tome-15-Test-32191.html" title="Voir la fiche album de Buck Danny -15- "NC-22654" ne répond plus"><img src="/cover.jpg" alt="Buck Danny -15- "NC-22654" ne répond plus"></a>
            <a class="bdt-sh-couvs-titre" href="/BD-Buck-Danny-Tome-15-Test-32191.html">
            <b>Tome 15<span class="bdt-numa"></span></b> <span>&quot;NC-22654&quot; ne répond plus</span></a></li></ul>"""
        val album = BedethequeParser.albums(html, BedethequeParser.BASE).single()
        assertEquals("Buck Danny", album.series)
        assertEquals("15", album.tome)
        assertEquals("\"NC-22654\" ne répond plus", album.title)
        assertEquals("https://www.bedetheque.com/cover.jpg", album.coverUrl)
    }

    @Test fun searchPreservesSpecialNumberSuffix() {
        val html = searchPage("""<ul class="bdt-liste bdt-liste--cv"><li><a href="/BD-Test-123.html">
            <span class="bdt-liste-libelle"><span class="bdt-liste-l1"><b>Astérix</b></span>
            <span class="bdt-liste-l2"><span class="bdt-liste-num">#32<span class="bdt-numa">Pub</span></span><span class="bdt-liste-titre">Publicité</span></span></span>
            </a></li></ul>""")
        val hit = requireNotNull(BedethequeParser.search(html, BedethequeParser.BASE)).albums.single()
        assertEquals("32Pub", hit.tome)
        assertEquals("Astérix", hit.series)
    }

    @Test fun emptyTooBroadAndBareFormAreDistinguished() {
        val empty = searchPage("""<p class="bdt-liste-vide">La recherche ne renvoie aucun résultat.</p>""")
        assertEquals(BedethequeResults(), BedethequeParser.search(empty, BedethequeParser.BASE))
        val tooBroad = searchPage("""<p class="bdt-liste-vide is-trop">Votre recherche retourne plus de 3000 albums.</p>""")
        assertEquals(BedethequeResults(tooBroad = true), BedethequeParser.search(tooBroad, BedethequeParser.BASE))
        // Without a same-site Referer the site ignores the query and serves only the search form.
        val bareForm = """<html><section class="bdt bdt-dense bdt-qs"><form method="get"></form></section></html>"""
        assertNull(BedethequeParser.search(bareForm, BedethequeParser.BASE))
    }

    @Test fun isbnResultsUseCurrentDomAndDeduplicateAlbumIds() {
        // One album, twenty-one editions: every edition row links to album 100.
        val hits = requireNotNull(BedethequeParser.search(fixture("search_isbn_asterix25"), BedethequeParser.BASE)).albums
        assertEquals(1, hits.size)
        assertEquals("100", BedethequeParser.albumId(hits.single().bedethequeUrl))
        assertEquals("Astérix", hits.single().series)
        assertEquals("25", hits.single().tome)
        assertEquals("Le Grand Fossé", hits.single().title)
        assertEquals("Les Éditions Albert René", hits.single().publisher)
        assertTrue(hits.single().coverUrl.contains("Couv_100"))
    }

    @Test fun seriesSearchHasRealTitlesAndCovers() {
        val page = requireNotNull(BedethequeParser.search(fixture("search_buckdanny"), BedethequeParser.BASE))
        val hits = page.albums
        assertFalse(page.tooBroad)
        assertTrue(hits.size > 20)
        assertTrue(hits.any { it.series.contains("Buck Danny") })
        assertTrue(hits.all { it.title.isNotBlank() && it.coverUrl.startsWith("https://") })
        // Titles keep the search-term highlight's text, and folded rows of a series are included.
        assertTrue(hits.any { it.series == "Buck Danny" && it.tome == "17" && it.title == "Buck Danny contre Lady X" })
        assertEquals(hits.size, hits.distinctBy { BedethequeParser.albumId(it.bedethequeUrl) }.size)
    }

    @Test fun limitedSearchParsesOnlyTheFirstAlbumsButTheSameOnes() {
        val html = fixture("search_buckdanny")
        val all = requireNotNull(BedethequeParser.search(html, BedethequeParser.BASE)).albums
        val first = requireNotNull(BedethequeParser.search(html, BedethequeParser.BASE, limit = 25)).albums
        assertEquals(all.take(25), first)
        // Twenty-one edition rows of one album still make one album.
        val isbn = requireNotNull(BedethequeParser.search(fixture("search_isbn_asterix25"), BedethequeParser.BASE, limit = 1)).albums
        assertEquals("100", BedethequeParser.albumId(isbn.single().bedethequeUrl))
        assertEquals(all, requireNotNull(BedethequeParser.search(html, BedethequeParser.BASE, limit = all.size + 50)).albums)
    }

    @Test fun aLimitedSearchKeepsTheFrenchSeriesTheSiteListsLast() {
        // The site sorts by label: the French "Blake et Mortimer" came at row 342 of 470.
        fun row(id: Int, label: String) = """<li class="bdt-liste-pli"><a href="/BD-Blake-$id.html">
            <span class="bdt-liste-l1"><b>$label</b></span><span class="bdt-liste-l2"><span class="bdt-liste-num">#$id</span>
            <span class="bdt-liste-titre">Album $id</span></span></a></li>"""
        val labels = listOf("Blake and Mortimer (The Adventures of)", "Blake e Mortimer (en italien)",
            "Blake en Mortimer (Lombard Collectie)", "Blake et Mortimer (Divers)", "Blake et Mortimer (Les Aventures de)")
        val html = searchPage("""<ul class="bdt-liste bdt-liste--cv">""" +
            labels.withIndex().joinToString("") { (i, label) -> row(i + 1, label) } + "</ul>")
        val hits = requireNotNull(BedethequeParser.search(html, BedethequeParser.BASE, limit = 2, query = "Blake et Mortimer")).albums
        // Which rows are kept matters; the screen orders them itself (see groupEditions).
        assertEquals(setOf("Blake et Mortimer (Les Aventures de)", "Blake et Mortimer (Divers)"), hits.map { it.series }.toSet())
        val unranked = requireNotNull(BedethequeParser.search(html, BedethequeParser.BASE, limit = 2)).albums
        assertEquals(labels.take(2), unranked.map { it.series })
    }

    @Test fun albumMetadataIncludesRolesIsbnPriceAndSeries() {
        val album = requireNotNull(BedethequeParser.album(fixture("album_asterix25"), albumUrl))
        assertEquals("Le Grand Fossé", album.title)
        assertEquals("Astérix", album.series)
        assertEquals("25", album.tome)
        assertEquals("Albert Uderzo", album.writer)
        assertEquals("Albert Uderzo", album.penciller)
        assertEquals("", album.colorist) // "<Quadrichromie>" is a placeholder, not a person
        assertEquals("Les Éditions Albert René", album.publisher)
        assertEquals("9782864970002", album.isbn)
        assertEquals("44", album.pages)
        assertEquals("04/1980", album.date)
        assertEquals("Format normal", album.format)
        assertEquals("de 5 à 10 euros", album.price)
        assertEquals("3.5", album.rating) // the album's aggregate, not a reader review's
        assertTrue(album.summary.startsWith("Rien ne va plus chez les Gaulois"))
        assertFalse(album.summary.contains("Lire la suite"))
        assertTrue(album.coverUrl.contains("Couv_100"))
        assertEquals("https://www.bedetheque.com/serie-59-BD-Asterix.html", album.seriesUrl)
    }

    @Test fun albumTitleSurvivesUnescapedQuoteInHiddenAltTitle() {
        // The page's <input id="AltTitle" value="Buck Danny -15- "NC-22654" ne répond plus"> is cut at the quote.
        val url = "https://www.bedetheque.com/BD-Buck-Danny-Tome-15-NC-22654-ne-repond-plus-32191.html"
        val album = requireNotNull(BedethequeParser.album(fixture("album_buckdanny15"), url))
        assertEquals("\"NC-22654\" ne répond plus", album.title)
        assertEquals("Buck Danny", album.series)
        assertEquals("15", album.tome)
        assertEquals("Jean-Michel Charlier", album.writer)
        assertEquals("Victor Hubinon", album.penciller)
        assertEquals("01/1957", album.date)
        assertEquals("https://www.bedetheque.com/serie-101-BD-Buck-Danny.html", album.seriesUrl)
    }

    @Test fun albumSheetMergesStoryboardRepeatedRolesAndSpecialNumbers() {
        val html = """<input id="IdAlbum" value="1"><input id="AltTitle" value="Series -2- Title">
            <article class="bdt-edition" id="ed-1"><dl class="bdt-sheet bdt-sheet--compact"><dt>Titre</dt><dd><b>Edition</b></dd></dl></article>
            <aside id="sidebar"><dl class="bdt-sheet">
            <dt>Série</dt><dd><a href="https://www.bedetheque.com/serie-7-BD-Series.html">Nombrils (Les)</a></dd>
            <dt>Titre</dt><dd>Title</dd>
            <dt>Tome</dt><dd>2<span class="bdt-numa">'</span></dd>
            <dt>Scénario</dt><dd><a href="/auteur-1">Doe, Jane</a></dd><dd><a href="/auteur-4">Delaf</a></dd>
            <dt>Storyboard</dt><dd><a href="/auteur-2">Smith, John</a></dd>
            <dt>Encrage</dt><dd><a href="/auteur-3">Doe, Jane</a></dd>
            <dt>Dépôt légal</dt><dd>10/2011 <span class="bdt-dim">· parution 06/10/2011</span></dd>
            </dl></aside><meta itemprop="ratingValue" content="4.5">"""
        val album = requireNotNull(BedethequeParser.album(html, albumUrl))
        assertEquals("Jane Doe, Delaf, John Smith", album.writer)
        assertEquals("Jane Doe", album.inker)
        assertEquals("4.5", album.rating)
        assertEquals("Title", album.title)
        assertEquals("Nombrils (Les)", album.series)
        assertEquals("2'", album.tome)
        assertEquals("10/2011", album.date)
        assertEquals("https://www.bedetheque.com/serie-7-BD-Series.html", album.seriesUrl)
    }

    @Test fun withoutSidebarOnlyThisAlbumsEditionIsRead() {
        val html = """<input id="IdAlbum" value="141011"><input type="hidden" value="Les ignorants" id="AltTitle">
            <h1><a href="https://www.bedetheque.com/serie-30033-BD-Ignorants.html">Les ignorants</a></h1>
            <article class="bdt-edition" id="ed-159692"><dl class="bdt-sheet"><dt>Titre</dt><dd><b>Réédition</b></dd>
            <dt>Dessin</dt><dd><a href="/auteur-9">Other, Artist</a></dd></dl></article>
            <article class="bdt-edition" id="ed-141011"><dl class="bdt-sheet"><dt>Titre</dt><dd><b>Les ignorants</b></dd>
            <dt>Dessin</dt><dd><a href="/auteur-187-BD-Davodeau-Etienne.html">Davodeau, Étienne</a></dd></dl></article>"""
        val album = requireNotNull(BedethequeParser.album(html, albumUrl))
        assertEquals("Les ignorants", album.title)
        assertEquals("Les ignorants", album.series)
        assertEquals("", album.tome) // a one-shot has no number
        assertEquals("Étienne Davodeau", album.penciller)
    }

    @Test fun seriesAndAlbumsUseCurrentDom() {
        val series = requireNotNull(BedethequeParser.series(fixture("series_asterix"),
            "https://www.bedetheque.com/serie-59-BD-Asterix.html"))
        assertEquals("Astérix", series.title)
        assertEquals("Humour", series.genre)
        assertTrue(series.summary.startsWith("Cette série regroupe l'ensemble des albums"))
        assertEquals("https://www.bedetheque.com/albums-59-BD-Asterix.html", series.albumsUrl)
        val albums = BedethequeParser.albums(fixture("albums_asterix"), series.albumsUrl)
        assertTrue(albums.size >= 40)
        assertTrue(albums.all { it.series == "Astérix" && it.coverUrl.startsWith("https://") })
        assertTrue(albums.any { it.tome == "25" && it.title == "Le Grand Fossé" })
        assertTrue(albums.any { it.tome == "2'" && it.title == "La serpe d'or" })
        assertTrue(albums.any { it.tome == "" && it.title == "Mini-histoires" })
    }

    @Test fun malformedPagesAreEmptyAndExternalLinksAreExcluded() {
        assertNull(BedethequeParser.album("<html>Unavailable</html>", albumUrl))
        assertNull(BedethequeParser.search("<html>Unavailable</html>", BedethequeParser.BASE))
        assertNull(BedethequeParser.series("<html>Unavailable</html>", "https://www.bedetheque.com/serie-59-BD-Asterix.html"))
        assertTrue(BedethequeParser.albums("<html>Unavailable</html>", BedethequeParser.BASE).isEmpty())
        val external = searchPage("""<ul class="bdt-liste"><li><a href="https://www.bedetheque.com.evil.test/BD-Test-1.html">
            <span class="bdt-liste-titre">Evil</span></a></li></ul>""")
        assertTrue(requireNotNull(BedethequeParser.search(external, BedethequeParser.BASE)).albums.isEmpty())
        assertFalse(BedethequeParser.trustedUrl("https://www.bedetheque.com.evil.test/BD-Test-1.html"))
        assertFalse(BedethequeParser.trustedUrl("http://www.bedetheque.com/BD-Test-1.html"))
    }

    @Test fun tenDigitIsbnIsConvertedToThirteenDigitSearch() {
        assertEquals("9782864970002", isbnQuery("2-86497-000-7"))
        assertEquals("9782864970002", isbnQuery("9782864970002"))
        assertNull(isbnQuery("Buck Danny"))
    }

    @Test fun authorWordsIgnoreCaseAccentsAndPunctuation() {
        assertEquals(listOf("van", "hamme", "jean"), BedethequeParser.words("Van Hamme, Jean"))
        assertTrue(BedethequeParser.words("Davodeau, Étienne").containsAll(BedethequeParser.words("étienne DAVODEAU")))
        assertFalse(BedethequeParser.words("Hammer").containsAll(BedethequeParser.words("hamme")))
    }

    @Test fun authorLookupTermsLeadWithTheSurname() {
        assertEquals(listOf("davodeau"), authorTerms("Davodeau"))
        assertEquals(listOf("albert uderzo", "uderzo", "albert"), authorTerms("Albert Uderzo"))
        assertEquals(listOf("jean van hamme", "van hamme", "hamme"), authorTerms("Jean Van Hamme"))
        assertEquals(listOf("herge"), authorTerms("Hergé"))
        assertTrue(authorTerms(" - ").isEmpty())
    }

    // Candidate lists are the site's /ajax/auteurs answers for the lookup term in the comment.
    @Test fun authorIsChosenOnlyWhenTheQueryNamesOnePerson() {
        val uderzo = listOf("51715" to "Uderzo-Ott, Monique", "148" to "Uderzo, Albert",
            "1183" to "Uderzo, Marcel", "12068" to "Uderzo, Sylvie") // "uderzo"
        assertEquals("148", bestAuthor(uderzo, "albert uderzo"))
        assertEquals("148", bestAuthor(uderzo, "Uderzo Albert"))
        assertNull(bestAuthor(uderzo, "uderzo")) // three namesakes, listed alphabetically: no guess
        val herge = listOf("82" to "Hergé", "22543" to "Hergé-Belle, Octave") // "herge"
        assertEquals("82", bestAuthor(herge, "herge"))
        assertEquals("150", bestAuthor(listOf("150" to "Van Hamme, Jean"), "jean van hamme")) // "van hamme"
        assertEquals("187", bestAuthor(listOf("187" to "Davodeau, Étienne"), "davodeau"))
        val hamme = listOf("58757" to "Hammer", "26090" to "Hammersley, Rob") // "hamme": prefixes only
        assertNull(bestAuthor(hamme, "hamme"))
        assertNull(bestAuthor(emptyList(), "les ignorants"))
    }
}
