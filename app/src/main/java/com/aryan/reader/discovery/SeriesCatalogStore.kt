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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * A series' bedetheque.com album list as last fetched: [albums] null when the site has no
 * such series. [checkedAt] is epoch milliseconds.
 */
@Serializable
internal data class StoredCatalog(val albums: List<ComicAlbum>?, val checkedAt: Long)

/**
 * The series checks, kept in app storage (not the cache, which the system may clear) so the
 * missing volumes stay known offline and a collection shows its suggestions at once.
 */
internal class SeriesCatalogStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): Map<String, StoredCatalog> = runCatching {
        if (!file.exists()) emptyMap() else json.decodeFromString<Map<String, StoredCatalog>>(file.readText())
    }.getOrElse {
        timber.log.Timber.tag("BDtheque").w(it, "Series store unreadable, starting over")
        emptyMap()
    }

    /** Written whole through a temporary file, so a crash mid-write keeps the previous version. */
    fun save(catalogs: Map<String, StoredCatalog>) {
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(json.encodeToString(catalogs.mapValues { (_, it) -> it.copy(albums = it.albums?.map(::slim)) }))
            if (!temp.renameTo(file)) { file.delete(); temp.renameTo(file) }
        }.onFailure { timber.log.Timber.tag("BDtheque").w(it, "Series store not written") }
    }

    /** What a gap card and its album sheet need; the sheet fetches the rest. */
    private fun slim(album: ComicAlbum) = ComicAlbum(
        bedethequeUrl = album.bedethequeUrl, title = album.title, series = album.series,
        tome = album.tome, date = album.date, coverUrl = album.coverUrl,
    )
}
