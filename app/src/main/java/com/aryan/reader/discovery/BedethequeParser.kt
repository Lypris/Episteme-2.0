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

import kotlinx.serialization.Serializable
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.text.Normalizer

@Serializable
data class ComicAlbum(
    val bedethequeUrl: String,
    val title: String = "",
    val series: String = "",
    val tome: String = "",
    val writer: String = "",
    val penciller: String = "",
    val inker: String = "",
    val colorist: String = "",
    val letterer: String = "",
    val coverArtist: String = "",
    val publisher: String = "",
    val collection: String = "",
    val date: String = "",
    val isbn: String = "",
    val pages: String = "",
    val format: String = "",
    val genre: String = "",
    val rating: String = "",
    val summary: String = "",
    val price: String = "",
    val coverUrl: String = "",
    val seriesUrl: String = "",
) {
    val authors: String get() = listOf(writer, penciller, colorist).filter(String::isNotBlank).distinct().joinToString(", ")
}

data class ComicSeries(val title: String, val genre: String, val summary: String, val albumsUrl: String)

/** One search results page; [tooBroad] is the site's "Précisez votre recherche" (over 3000 hits). */
data class BedethequeResults(val albums: List<ComicAlbum> = emptyList(), val tooBroad: Boolean = false)

/**
 * Reads the bedetheque.com pages. Selectors follow the site's 2026 "bdt-*" redesign; the
 * older "search-list" / "infos-albums" markup is gone.
 */
object BedethequeParser {
    const val BASE = "https://www.bedetheque.com"
    private val albumPath = Regex("/BD-.+-([0-9]+)\\.html")
    private val seriesPath = Regex("/serie-([0-9]+)-BD-(.+)\\.html")
    private val altTitle = Regex("^(.*?)\\s+-([^-]+)-\\s+(.+)$")

    fun albumId(url: String): String? = runCatching { albumPath.matchEntire(URI(url).path)?.groupValues?.get(1) }.getOrNull()
    fun trustedUrl(url: String): Boolean = runCatching {
        val uri = URI(url)
        uri.scheme == "https" && uri.host == "www.bedetheque.com" && uri.userInfo == null && uri.port == -1
    }.getOrDefault(false)
    private fun seriesUrl(url: String): Boolean =
        trustedUrl(url) && runCatching { seriesPath.matches(URI(url).path) }.getOrDefault(false)

    /**
     * Parses a /search/albums results page — its first [limit] albums — or returns null when
     * [html] is not one: the site answers a query sent without a same-site Referer with the bare
     * search form.
     */
    fun search(html: String, url: String, limit: Int = Int.MAX_VALUE, query: String? = null): BedethequeResults? {
        val doc = Jsoup.parse(bestRows(html, limit, query), url)
        val section = doc.selectFirst("section.bdt-resultats") ?: return null
        val albums = section.select("ul.bdt-liste > li").mapNotNull { li ->
            val link = li.selectFirst("a[href]") ?: return@mapNotNull null
            val albumUrl = link.absUrl("href").substringBefore('#')
            if (!trustedUrl(albumUrl) || albumId(albumUrl) == null) return@mapNotNull null
            val series = link.selectFirst(".bdt-liste-l1 > b")?.text().orEmpty()
            val title = link.selectFirst(".bdt-liste-titre")?.text().orEmpty().ifBlank { series }
            if (title.isBlank()) return@mapNotNull null
            ComicAlbum(
                bedethequeUrl = albumUrl, title = title, series = series,
                tome = tome(link.selectFirst(".bdt-liste-num")),
                publisher = link.selectFirst(".bdt-liste-editeur")?.text().orEmpty(),
                coverUrl = link.selectFirst(".bdt-liste-loupe")?.attr("rel")?.takeIf { it.startsWith("https://") }
                    ?: link.selectFirst("img")?.absUrl("src").orEmpty(),
            )
        }.distinctBy { albumId(it.bedethequeUrl) }.take(limit)
        return BedethequeResults(albums, tooBroad = albums.isEmpty() && section.selectFirst(".bdt-liste-vide.is-trop") != null)
    }

    private val rowAlbum = Regex("href=\"[^\"#]*-([0-9]+)\\.html")
    private val rowLabel = Regex("bdt-liste-l1\">\\s*<b>(.*?)</b>", RegexOption.DOT_MATCHES_ALL)

    /**
     * The result rows that bring the best [limit] distinct albums, best first, as a page to
     * parse. A broad listing ("tintin": 2000+ rows, 5 MB) takes seconds to parse whole on a
     * phone, and the site sorts rows by series label: "Blake et Mortimer (Les Aventures de)",
     * the French series, only starts at row 342, after the English, Italian, Dutch… ones.
     */
    private fun bestRows(html: String, limit: Int, query: String?): String {
        if (limit == Int.MAX_VALUE) return html
        val start = html.indexOf("<ul class=\"bdt-liste")
        val open = if (start < 0) -1 else html.indexOf('>', start)
        val end = if (open < 0) -1 else html.indexOf("</ul>", open)
        if (end < 0) return html
        class Row(val text: String, val album: String?, val tier: Int, val index: Int)
        val rows = mutableListOf<Row>()
        var from = open + 1
        var row = html.indexOf("</li>", from)
        while (row in 0 until end) {
            val text = html.substring(from, row + "</li>".length)
            val label = rowLabel.find(text)?.groupValues?.get(1)
                ?.let { org.jsoup.parser.Parser.unescapeEntities(it.replace(Regex("<[^>]+>"), ""), false).trim() }.orEmpty()
            rows += Row(text, rowAlbum.find(text)?.groupValues?.get(1), rowTier(label, query), rows.size)
            from = row + "</li>".length
            row = html.indexOf("</li>", from)
        }
        val albums = HashSet<String>()
        val kept = rows.sortedWith(compareBy({ it.tier }, { it.index })).filter { candidate ->
            albums.size < limit && (candidate.album == null || albums.add(candidate.album))
        }
        return html.substring(0, open + 1) + kept.joinToString("") { it.text } + "</ul></section></body></html>"
    }

    /**
     * 0: the series the query names, in French ("Blake et Mortimer (Les Aventures de)" for
     * "blake et mortimer"); 1: another French label holding every query word; 2: any other
     * label not marked as a translation; 3: a marked translation ("Murena (en portugais)").
     */
    private fun rowTier(label: String, query: String?): Int {
        val words = query?.let(::words).orEmpty()
        if (words.isEmpty()) return 2 // No query to rank by: the site's order.
        if (editionLanguage(ComicAlbum("", series = label)) != "fr") return 3
        if (baseSeries(label) == seriesKey(query.orEmpty())) return 0
        return if (words(label).containsAll(words)) 1 else 2
    }

    /** The cover grid of an albums-<id>-BD-<name>.html page, dated from the page's album list. */
    fun albums(html: String, url: String): List<ComicAlbum> {
        val doc = Jsoup.parse(html, url)
        val series = doc.selectFirst("h1 a")?.text().orEmpty()
        val dates = doc.select("ul.bdt-box-albums-liste > li > a[href]").mapNotNull { a ->
            val id = albumId(a.absUrl("href").substringBefore('#')) ?: return@mapNotNull null
            id to a.selectFirst(".bdt-box-albums-dl")?.text()?.trim().orEmpty()
        }.toMap()
        return doc.select("ul.bdt-sh-couvs > li").mapNotNull { li ->
            val caption = li.selectFirst("a.bdt-sh-couvs-titre") ?: return@mapNotNull null
            val albumUrl = caption.absUrl("href").substringBefore('#')
            if (!trustedUrl(albumUrl) || albumId(albumUrl) == null) return@mapNotNull null
            // The caption is valid HTML even where the title/alt attributes carry unescaped quotes.
            val title = caption.selectFirst("span:not(.bdt-numa)")?.text().orEmpty()
            if (title.isBlank()) return@mapNotNull null
            ComicAlbum(
                bedethequeUrl = albumUrl, title = title, series = series, tome = tome(caption.selectFirst("b")),
                date = dates[albumId(albumUrl)].orEmpty(), coverUrl = li.selectFirst("img")?.absUrl("src").orEmpty(),
            )
        }.distinctBy { albumId(it.bedethequeUrl) }
    }

    /** "#17" + numa "C1" → "17C1", "Tome 2" + numa "'" → "2'", numa-only "HS1A" → "HS1A". */
    private fun tome(number: Element?): String {
        number ?: return ""
        val base = number.ownText().trim().removePrefix("#").removePrefix("Tome").trim()
        return (base + number.selectFirst(".bdt-numa")?.text().orEmpty()).replace(Regex("\\s+"), "")
    }

    fun album(html: String, url: String): ComicAlbum? {
        val doc = Jsoup.parse(html, url)
        val id = doc.selectFirst("#IdAlbum")?.attr("value").orEmpty()
        // The sidebar sheet describes the album (with Série / Tome); every edition then repeats
        // its own sheet, so fall back to this album's edition — never to all of them.
        val rows = rows(doc.selectFirst("#sidebar dl.bdt-sheet")).takeIf { it.isNotEmpty() }
            ?: rows((doc.getElementById("ed-$id") ?: doc.selectFirst("article.bdt-edition"))?.selectFirst("dl.bdt-sheet"))
        if (rows.isEmpty()) return null
        fun cells(vararg labels: String) = rows.filter { it.first in labels }.flatMap { it.second }
        fun value(vararg labels: String): String = cells(*labels).firstOrNull()
            ?.clone()?.also { it.select(".bdt-dim, script, style").remove() }?.text().orEmpty()
        fun role(vararg labels: String): String = cells(*labels)
            .flatMap { cell -> cell.select("a[href*=auteur-]").map { it.text().trim() } }
            .filter { it.isNotBlank() && !it.startsWith("<") }
            .map { name -> if (", " in name) name.substringAfter(", ") + " " + name.substringBefore(", ") else name }
            .distinct().joinToString(", ")
        // The hidden AltTitle input is not escaped: a quote in the title truncates it.
        val alternate = altTitle.matchEntire(doc.selectFirst("#AltTitle")?.attr("value").orEmpty())
        val seriesLink = cells("serie").firstNotNullOfOrNull { it.selectFirst("a[href]") }?.takeIf { seriesUrl(it.absUrl("href")) }
            ?: doc.select("a[href]").firstOrNull { seriesUrl(it.absUrl("href")) }
        val price = doc.selectFirst("#prix_bdfugue")?.attr("value").orEmpty()
        return ComicAlbum(
            bedethequeUrl = url,
            title = value("titre").ifBlank { alternate?.groupValues?.get(3).orEmpty() },
            series = value("serie").ifBlank { doc.selectFirst("h1 a")?.text() ?: alternate?.groupValues?.get(1) ?: seriesLink?.text().orEmpty() },
            tome = value("tome").replace(Regex("\\s+"), "").ifBlank { alternate?.groupValues?.get(2).orEmpty() },
            writer = role("scenario", "storyboard"), penciller = role("dessin"), inker = role("encrage"),
            colorist = role("couleurs"), letterer = role("lettrage"), coverArtist = role("couverture"),
            publisher = value("editeur").ifBlank { microdata(doc, "publisher") },
            collection = value("collection"), date = value("depot legal", "parution"),
            isbn = doc.selectFirst("#EAN")?.attr("value").orEmpty()
                .ifBlank { doc.selectFirst("#EANs")?.attr("value").orEmpty().split(';', ',').first() }
                .ifBlank { value("ean/isbn", "isbn") },
            pages = value("planches"), format = value("format"),
            genre = genres(doc),
            rating = doc.selectFirst("[itemprop=aggregateRating] [itemprop=ratingValue]")?.text()
                ?: microdata(doc, "ratingValue"),
            summary = doc.selectFirst("[itemprop=description]")?.clone()?.also { it.select("a").remove() }?.text()
                .orEmpty().ifBlank { summary(doc) },
            price = if (price.isBlank() || price == "0") value("estimation") else price,
            coverUrl = doc.selectFirst("#Couverture")?.attr("value").orEmpty()
                .ifBlank { doc.selectFirst("meta[property=og:image]")?.attr("content").orEmpty() }
                .ifBlank { doc.selectFirst("[itemprop=image]")?.absUrl("src").orEmpty() },
            seriesUrl = seriesLink?.absUrl("href").orEmpty(),
        ).takeIf { it.title.isNotBlank() }
    }

    /** A `<dl>` as (folded label, values): one `<dt>` may be followed by several `<dd>`. */
    private fun rows(sheet: Element?): List<Pair<String, List<Element>>> {
        val rows = mutableListOf<Pair<String, MutableList<Element>>>()
        sheet?.children()?.forEach { child ->
            when (child.tagName()) {
                "dt" -> rows += fold(child.text().trim().trimEnd(':').trim()) to mutableListOf()
                "dd" -> rows.lastOrNull()?.second?.add(child)
            }
        }
        return rows
    }

    fun series(html: String, url: String): ComicSeries? {
        val match = seriesPath.matchEntire(runCatching { URI(url).path }.getOrNull().orEmpty()) ?: return null
        val doc = Jsoup.parse(html, url)
        val heading = doc.selectFirst("h1") ?: return null
        return ComicSeries(
            heading.selectFirst("a")?.text() ?: heading.text(),
            genres(doc), doc.selectFirst("p.bdt-sh-resume")?.text().orEmpty().ifBlank { summary(doc) },
            "$BASE/albums-${match.groupValues[1]}-BD-${match.groupValues[2]}.html",
        )
    }

    private fun genres(doc: Document) = doc.select("a.bdt-sh-genre").map { it.text().trim() }
        .filter(String::isNotBlank).distinct().joinToString(", ")
    private fun summary(doc: Document) = doc.selectFirst("meta[name=description]")?.attr("content").orEmpty()
        .replace(Regex("^Tout sur la s[eé]rie.*?:\\s*", RegexOption.IGNORE_CASE), "").trim()
    private fun microdata(doc: Document, name: String): String = doc.selectFirst("[itemprop=$name]")?.let {
        it.attr("content").ifBlank { it.selectFirst("[itemprop=name]")?.text() ?: it.text() }
    }.orEmpty()
    private fun fold(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase()
    /** Accent- and case-folded words: "Van Hamme, Jean" → [van, hamme, jean]. */
    internal fun words(value: String): List<String> = fold(value).split(Regex("[^\\p{L}\\p{N}]+")).filter(String::isNotBlank)
}
