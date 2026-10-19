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

@Serializable
data class BookMetadata(
    val title: String = "",
    val subtitle: String = "",
    val authors: List<String> = emptyList(),
    val publisher: String = "",
    val publishedDate: String = "",
    val description: String = "",
    val isbn13: String = "",
    val isbn10: String = "",
    val pageCount: Int = 0,
    val categories: List<String> = emptyList(),
    val language: String = "",
    val coverUrl: String = "",
    val previewLink: String = "",
    val source: String = "",
) {
    val authorsText: String get() = authors.joinToString(", ")
    val categoriesText: String get() = categories.joinToString(", ")
}

/**
 * Google Books API client for searching books by ISBN or title.
 * Free API, no key required for basic searches.
 */
class GoogleBooksClient {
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
        search("isbn:$cleanIsbn").firstOrNull()
    }

    suspend fun searchByTitle(title: String, maxResults: Int = 10): List<BookMetadata> = withContext(Dispatchers.IO) {
        search(title, maxResults)
    }

    private suspend fun search(query: String, maxResults: Int = 10): List<BookMetadata> {
        val encodedQuery = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.googleapis.com/books/v1/volumes?q=$encodedQuery&maxResults=$maxResults&printType=books"

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()

        val responseBody = http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                timber.log.Timber.tag("GoogleBooks").w("HTTP ${response.code}")
                return emptyList()
            }
            response.body?.string() ?: throw IOException("Empty response from Google Books")
        }

        return parseGoogleBooksResponse(responseBody)
    }

    @Serializable
    private data class GoogleBooksResponse(
        val items: List<GoogleBookItem>? = null
    )

    @Serializable
    private data class GoogleBookItem(
        val volumeInfo: VolumeInfo
    )

    @Serializable
    private data class VolumeInfo(
        val title: String? = null,
        val subtitle: String? = null,
        val authors: List<String>? = null,
        val publisher: String? = null,
        val publishedDate: String? = null,
        val description: String? = null,
        val pageCount: Int? = null,
        val categories: List<String>? = null,
        val language: String? = null,
        val imageLinks: ImageLinks? = null,
        val previewLink: String? = null,
        val industryIdentifiers: List<IndustryIdentifier>? = null
    )

    @Serializable
    private data class ImageLinks(
        val thumbnail: String? = null,
        val smallThumbnail: String? = null
    )

    @Serializable
    private data class IndustryIdentifier(
        val type: String,
        val identifier: String
    )

    private fun parseGoogleBooksResponse(responseBody: String): List<BookMetadata> {
        return try {
            val response = json.decodeFromString<GoogleBooksResponse>(responseBody)
            response.items?.mapNotNull { item ->
                val info = item.volumeInfo
                val title = info.title ?: return@mapNotNull null

                val isbn13 = info.industryIdentifiers?.firstOrNull { it.type == "ISBN_13" }?.identifier ?: ""
                val isbn10 = info.industryIdentifiers?.firstOrNull { it.type == "ISBN_10" }?.identifier ?: ""

                BookMetadata(
                    title = title,
                    subtitle = info.subtitle ?: "",
                    authors = info.authors ?: emptyList(),
                    publisher = info.publisher ?: "",
                    publishedDate = info.publishedDate ?: "",
                    description = info.description ?: "",
                    isbn13 = isbn13,
                    isbn10 = isbn10,
                    pageCount = info.pageCount ?: 0,
                    categories = info.categories ?: emptyList(),
                    language = info.language ?: "",
                    coverUrl = info.imageLinks?.thumbnail?.replace("http://", "https://") ?: "",
                    previewLink = info.previewLink ?: "",
                    source = "Google Books"
                )
            } ?: emptyList()
        } catch (e: Exception) {
            timber.log.Timber.tag("GoogleBooks").e(e, "Failed to parse response")
            emptyList()
        }
    }
}
