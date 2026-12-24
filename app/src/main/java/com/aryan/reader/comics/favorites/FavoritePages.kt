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
package com.aryan.reader.comics.favorites

import com.aryan.reader.dashboardCaption
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.discovery.seriesOf
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.security.MessageDigest
import java.text.Normalizer

/**
 * A page the reader starred. The captions are those of the album at that time, so that the page still
 * says where it comes from once its album has left the library.
 */
internal data class FavoritePage(
    val bookId: String,
    /** 0-based. */
    val page: Int,
    val addedAt: Long,
    val title: String = "",
    val subtitle: String = "",
    val series: String? = null,
    val note: String? = null,
    /** Width / height of the saved image; 0 until it has been saved. */
    val aspectRatio: Float = 0f,
) {
    val id: String = favoritePageId(bookId, page)

    /** What the gallery groups by: the series, or the album itself outside any series. */
    val group: String get() = series?.takeIf(String::isNotBlank) ?: title
}

/** Safe as a file name whatever the book id holds (paths, URIs...). */
internal fun favoritePageId(bookId: String, page: Int): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bookId.toByteArray(Charsets.UTF_8))
    return digest.take(16).joinToString("") { "%02x".format(it) } + "-" + page
}

internal data class FavoritePagesFile(
    val pages: List<FavoritePage>,
    /** True when all or part of the file could not be read: keep a copy before writing over it. */
    val damaged: Boolean,
)

private const val FORMAT_VERSION = 1

internal fun serializeFavoritePages(pages: List<FavoritePage>): String {
    val entries = JSONArray()
    pages.forEach { page ->
        entries.put(
            JSONObject()
                .put("bookId", page.bookId)
                .put("page", page.page)
                .put("addedAt", page.addedAt)
                .put("title", page.title)
                .put("subtitle", page.subtitle)
                .put("aspect", page.aspectRatio.toDouble())
                .apply {
                    page.series?.let { put("series", it) }
                    page.note?.let { put("note", it) }
                },
        )
    }
    return JSONObject().put("version", FORMAT_VERSION).put("pages", entries).toString()
}

internal fun parseFavoritePages(text: String): FavoritePagesFile {
    val entries = try {
        JSONObject(text).getJSONArray("pages")
    } catch (_: JSONException) {
        return FavoritePagesFile(emptyList(), damaged = true)
    }
    val pages = (0 until entries.length()).mapNotNull { index -> entries.optJSONObject(index)?.let(::parseFavoritePage) }
    return FavoritePagesFile(mergeFavoritePages(emptyList(), pages), damaged = pages.size < entries.length())
}

private fun parseFavoritePage(entry: JSONObject): FavoritePage? {
    val bookId = entry.optString("bookId")
    val page = entry.optInt("page", -1)
    if (bookId.isEmpty() || page < 0) return null
    return FavoritePage(
        bookId = bookId,
        page = page,
        addedAt = entry.optLong("addedAt", 0L),
        title = entry.optString("title"),
        subtitle = entry.optString("subtitle"),
        series = entry.optString("series").takeIf(String::isNotBlank),
        note = entry.optString("note").takeIf(String::isNotBlank),
        aspectRatio = entry.optDouble("aspect", 0.0).toFloat().takeIf { it.isFinite() && it > 0f } ?: 0f,
    )
}

/** [current] and [added], the latest first; a page already in [current] stays as it is. */
internal fun mergeFavoritePages(current: List<FavoritePage>, added: List<FavoritePage>): List<FavoritePage> =
    (current + added).distinctBy { it.id }.sortedByDescending { it.addedAt }

/** The captions of [pages] brought up to date with the library; an album it no longer holds keeps its own. */
internal fun withCurrentCaptions(pages: List<FavoritePage>, books: List<RecentFileItem>): List<FavoritePage> {
    val wanted = pages.mapTo(HashSet()) { it.bookId }
    val byId = books.filter { it.bookId in wanted && !it.isDeleted }.associateBy { it.bookId }
    return pages.map { page -> byId[page.bookId]?.let(page::captionedBy) ?: page }
}

internal fun FavoritePage.captionedBy(book: RecentFileItem): FavoritePage {
    val caption = dashboardCaption(book)
    return copy(title = caption.title, subtitle = caption.subtitle, series = seriesOf(book))
}

internal data class FavoriteGroup(val name: String, val count: Int)

/** The series of the gallery's filter, alphabetically. */
internal fun favoriteGroups(pages: List<FavoritePage>): List<FavoriteGroup> =
    pages.filter { it.group.isNotBlank() }.groupingBy { it.group }.eachCount()
        .map { FavoriteGroup(it.key, it.value) }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

/** The name of a shared image. The share folder only takes ASCII, so accents are dropped, not the letters. */
internal fun favoriteShareName(page: FavoritePage): String {
    val album = listOf(page.title, page.subtitle).filter(String::isNotBlank).joinToString(" - ")
    val ascii = Normalizer.normalize(album, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        .replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').take(90)
    return "${ascii.ifEmpty { "page" }}_p${page.page + 1}.jpg"
}
