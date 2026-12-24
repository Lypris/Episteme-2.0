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
package com.aryan.reader.comics.finish

import android.content.Context
import com.aryan.reader.comics.journal.writeAtomically
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import timber.log.Timber
import java.io.File

internal const val MAX_STARS = 5

/**
 * The user's stars per book id. A file that cannot be read is set aside, never overwritten.
 *
 * [dispatcher] must run one task at a time, in order: it is what serialises the file access.
 */
internal class AlbumRatingsStore(private val file: File, dispatcher: CoroutineDispatcher) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val _ratings = MutableStateFlow<Map<String, Int>>(emptyMap())
    private var writable = true

    val ratings: StateFlow<Map<String, Int>> = _ratings.asStateFlow()

    init {
        reload()
    }

    /** Reads the file again, e.g. after a backup was restored over it. */
    fun reload() {
        scope.launch { _ratings.value = load() }
    }

    /** Gives [bookId] 1 to [MAX_STARS] stars; null takes its rating away. */
    fun rate(bookId: String, stars: Int?) {
        // Queued behind the first load, which would otherwise be written over.
        scope.launch {
            val next = if (stars == null) _ratings.value - bookId else _ratings.value + (bookId to stars.coerceIn(1, MAX_STARS))
            _ratings.value = next
            if (!writable) return@launch
            try {
                writeAtomically(file, JSONObject(next).toString())
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "Ratings not written")
            }
        }
    }

    private fun load(): Map<String, Int> {
        writable = true
        if (!file.exists()) return emptyMap()
        return try {
            val json = JSONObject(file.readText())
            json.keys().asSequence().associateWith { json.getInt(it) }.filterValues { it in 1..MAX_STARS }
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "Ratings unreadable, set aside")
            writable = file.renameTo(File(file.parentFile, "${file.name}.unreadable-${System.currentTimeMillis()}"))
            emptyMap()
        }
    }

    companion object {
        private const val TAG = "AlbumRatings"

        @Volatile private var instance: AlbumRatingsStore? = null

        @OptIn(ExperimentalCoroutinesApi::class)
        fun get(context: Context): AlbumRatingsStore = instance ?: synchronized(this) {
            instance ?: AlbumRatingsStore(File(context.applicationContext.filesDir, "comics/ratings.json"), Dispatchers.IO.limitedParallelism(1))
                .also { instance = it }
        }
    }
}
