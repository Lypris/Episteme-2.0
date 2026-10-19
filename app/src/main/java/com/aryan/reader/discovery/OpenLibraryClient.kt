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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Prefix of the synthetic [ComicAlbum.bedethequeUrl] given to Open Library results. */
internal const val OPEN_LIBRARY_SCHEME = "openlibrary://"

/** Open Library results share the album list and detail sheet; they have no series/tome. */
internal fun BookMetadata.toAlbum(): ComicAlbum {
    val isbn = isbn13.ifBlank { isbn10 }
    return ComicAlbum(
        bedethequeUrl = OPEN_LIBRARY_SCHEME + previewLink.ifBlank { "https://openlibrary.org/isbn/$isbn" },
        title = title, writer = authorsText, publisher = publisher,
        collection = source, // shows where the result came from
        date = publishedDate, isbn = isbn, pages = if (pageCount > 0) pageCount.toString() else "",
        genre = categoriesText, summary = description, coverUrl = coverUrl,
    )
}

/**
 * Open Library API client: the fallback for books bedetheque.com does not know (novels etc.).
 */
class OpenLibraryClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    suspend fun searchByIsbn(isbn: String): BookMetadata? = withContext(Dispatchers.IO) {
        val cleanIsbn = isbn.replace(Regex("[\\s-]"), "")
        val url = "https://openlibrary.org/api/books?bibkeys=ISBN:$cleanIsbn&format=json&jscmd=data"

        val responseBody = http.newCall(request(url)).execute().use { response ->
            if (!response.isSuccessful) {
                timber.log.Timber.tag("OpenLibrary").w("HTTP ${response.code}")
                return@withContext null
            }
            response.body?.string() ?: throw IOException("Empty response")
        }

        parseOpenLibraryResponse(responseBody, cleanIsbn)
    }

    /** Free-text search, so author names match as well as titles. */
    suspend fun search(query: String, maxResults: Int = 10): List<BookMetadata> = withContext(Dispatchers.IO) {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url = "https://openlibrary.org/search.json?q=$encodedQuery&limit=$maxResults&fields=$SEARCH_FIELDS"

        val responseBody = http.newCall(request(url)).execute().use { response ->
            if (!response.isSuccessful) {
                timber.log.Timber.tag("OpenLibrary").w("HTTP ${response.code}")
                return@withContext emptyList()
            }
            response.body?.string() ?: throw IOException("Empty response")
        }

        parseSearchResponse(responseBody)
    }

    // Open Library asks API clients to identify themselves in the User-Agent.
    private fun request(url: String) = Request.Builder().url(url)
        .header("Accept", "application/json")
        .header("User-Agent", "shiroikuma-shosekietsuran (https://github.com/ShiroiKuma0/shiroikuma-shosekietsuran)")
        .build()

    private companion object {
        const val SEARCH_FIELDS = "key,title,author_name,publisher,first_publish_year,isbn,number_of_pages_median,subject,cover_i"
    }

    @Serializable
    private data class OpenLibraryBook(
        val title: String? = null,
        val subtitle: String? = null,
        val authors: List<Author>? = null,
        val publishers: List<Publisher>? = null,
        val publish_date: String? = null,
        val number_of_pages: Int? = null,
        val subjects: List<Subject>? = null,
        val cover: Cover? = null,
        val url: String? = null,
    )

    @Serializable
    private data class Author(val name: String? = null)

    @Serializable
    private data class Publisher(val name: String? = null)

    @Serializable
    private data class Subject(val name: String? = null)

    @Serializable
    private data class Cover(
        val small: String? = null,
        val medium: String? = null,
        val large: String? = null
    )

    @Serializable
    private data class SearchResponse(
        val docs: List<SearchDoc>? = null
    )

    @Serializable
    private data class SearchDoc(
        val title: String? = null,
        val author_name: List<String>? = null,
        val publisher: List<String>? = null,
        val first_publish_year: Int? = null,
        val isbn: List<String>? = null,
        val number_of_pages_median: Int? = null,
        val subject: List<String>? = null,
        val cover_i: Long? = null,
        val key: String? = null
    )

    private fun parseOpenLibraryResponse(responseBody: String, isbn: String): BookMetadata? {
        return try {
            val response = json.decodeFromString<Map<String, OpenLibraryBook>>(responseBody)
            val book = response["ISBN:$isbn"] ?: return null

            BookMetadata(
                title = book.title ?: return null,
                subtitle = book.subtitle ?: "",
                authors = book.authors?.mapNotNull { it.name } ?: emptyList(),
                publisher = book.publishers?.firstOrNull()?.name ?: "",
                publishedDate = book.publish_date ?: "",
                description = "",
                isbn13 = if (isbn.length == 13) isbn else "",
                isbn10 = if (isbn.length == 10) isbn else "",
                pageCount = book.number_of_pages ?: 0,
                categories = book.subjects?.mapNotNull { it.name } ?: emptyList(),
                language = "",
                coverUrl = book.cover?.large ?: book.cover?.medium ?: book.cover?.small ?: "",
                previewLink = book.url ?: "https://openlibrary.org/isbn/$isbn",
                source = "Open Library"
            )
        } catch (e: Exception) {
            timber.log.Timber.tag("OpenLibrary").e(e, "Failed to parse ISBN response")
            null
        }
    }

    private fun parseSearchResponse(responseBody: String): List<BookMetadata> {
        return try {
            val response = json.decodeFromString<SearchResponse>(responseBody)
            response.docs?.mapNotNull { doc ->
                val title = doc.title ?: return@mapNotNull null
                val isbn13 = doc.isbn?.firstOrNull { it.length == 13 } ?: ""
                val isbn10 = doc.isbn?.firstOrNull { it.length == 10 } ?: ""

                BookMetadata(
                    title = title,
                    subtitle = "",
                    authors = doc.author_name ?: emptyList(),
                    publisher = doc.publisher?.firstOrNull() ?: "",
                    publishedDate = doc.first_publish_year?.toString() ?: "",
                    description = "",
                    isbn13 = isbn13,
                    isbn10 = isbn10,
                    pageCount = doc.number_of_pages_median ?: 0,
                    categories = doc.subject?.take(3) ?: emptyList(),
                    language = "",
                    coverUrl = doc.cover_i?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" } ?: "",
                    previewLink = doc.key?.let { "https://openlibrary.org$it" } ?: "",
                    source = "Open Library"
                )
            } ?: emptyList()
        } catch (e: Exception) {
            timber.log.Timber.tag("OpenLibrary").e(e, "Failed to parse search response")
            emptyList()
        }
    }
}
