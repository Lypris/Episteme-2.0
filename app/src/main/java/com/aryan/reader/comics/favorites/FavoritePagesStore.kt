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

import android.content.Context
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.pdf.ReaderDocument
import com.aryan.reader.replaceAppOwnedFileAtomically
import com.aryan.reader.writeAndReplaceAppOwnedFileAtomically
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/**
 * The favourite pages of every book: `comics/favorites.json`, and an image of each page under
 * `comics/favorites/`. Every change runs in [scope], after the file has been read and one at a time;
 * the returned job is only of use to wait for it.
 */
internal class FavoritePagesStore(
    comicsDirectory: File,
    /** Runs file and bitmap work: never on the main thread. */
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val saveImage: suspend (ReaderDocument, Int, File) -> Float? = ::saveFavoritePageJpeg,
) {
    private val file = File(comicsDirectory, "favorites.json")
    private val images = File(comicsDirectory, "favorites")
    private val mutex = Mutex()

    private val _pages = MutableStateFlow<List<FavoritePage>>(emptyList())
    /** The latest first. */
    val pages: StateFlow<List<FavoritePage>> = _pages.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    /** False as long as an empty [pages] says nothing yet. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    init {
        launchSafely { mutex.withLock { ensureLoaded() } }
    }

    fun imageFile(page: FavoritePage): File = imageFile(page.id)

    /** Stars or unstars [page]; [book] gives the captions, completed later by [refreshCaptions] without it. */
    fun toggle(document: ReaderDocument, bookId: String, page: Int, book: RecentFileItem? = null): Job = launchSafely {
        val id = favoritePageId(bookId, page)
        var added = false
        update { current ->
            if (current.any { it.id == id }) {
                current.filterNot { it.id == id }
            } else {
                added = true
                val entry = FavoritePage(bookId, page, addedAt = now())
                mergeFavoritePages(current, listOf(book?.let(entry::captionedBy) ?: entry))
            }
        }
        if (added) saveImageOf(document, page, id) else deleteImageIfUnused(id)
    }

    /** Removes [page] but keeps its image, for [restore]; [discardImage] ends the undo period. */
    fun remove(page: FavoritePage): Job = launchSafely {
        update { current -> current.filterNot { it.id == page.id } }
    }

    fun restore(page: FavoritePage): Job = launchSafely {
        update { current -> mergeFavoritePages(current, listOf(page)) }
    }

    fun discardImage(page: FavoritePage): Job = launchSafely { deleteImageIfUnused(page.id) }

    fun setNote(page: FavoritePage, note: String): Job = launchSafely {
        val text = note.trim().takeIf(String::isNotEmpty)
        update { current -> current.map { if (it.id == page.id) it.copy(note = text) else it } }
    }

    fun refreshCaptions(books: List<RecentFileItem>): Job = launchSafely {
        update { current -> withCurrentCaptions(current, books) }
    }

    /** Saves the images still missing for [bookId], such as those cut short by leaving the album. */
    fun completeImages(document: ReaderDocument, bookId: String): Job = launchSafely {
        mutex.withLock { ensureLoaded() }
        _pages.value.filter { it.bookId == bookId && (it.aspectRatio <= 0f || !imageFile(it).isFile) }
            .forEach { saveImageOf(document, it.page, it.id) }
    }

    /** Reads the file again, after a backup has been restored over it. */
    fun reload(): Job = launchSafely {
        mutex.withLock {
            _loaded.value = false
            ensureLoaded()
        }
    }

    private fun imageFile(id: String) = File(images, "$id.jpg")

    private fun launchSafely(block: suspend () -> Unit): Job = scope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Favourite pages not updated")
        }
    }

    private suspend fun update(change: (List<FavoritePage>) -> List<FavoritePage>) {
        mutex.withLock {
            // An unreadable file is left alone: writing now would lose what it holds.
            if (!ensureLoaded()) return
            val next = change(_pages.value)
            if (next == _pages.value) return
            _pages.value = next
            write(next)
        }
    }

    private suspend fun saveImageOf(document: ReaderDocument, page: Int, id: String) {
        if (!images.isDirectory && !images.mkdirs()) throw IOException("No directory for the favourite pages")
        val staged = File.createTempFile("page", ".tmp", images)
        try {
            val aspect = saveImage(document, page, staged) ?: return
            mutex.withLock {
                // Unstarred meanwhile: nothing to keep.
                if (_pages.value.none { it.id == id }) return
                replaceAppOwnedFileAtomically(staged, imageFile(id))
                val next = _pages.value.map { if (it.id == id) it.copy(aspectRatio = aspect) else it }
                _pages.value = next
                write(next)
            }
        } finally {
            staged.delete()
        }
    }

    private suspend fun deleteImageIfUnused(id: String) {
        mutex.withLock { if (_loaded.value && _pages.value.none { it.id == id }) imageFile(id).delete() }
    }

    /** Under [mutex]. False when the file is there but cannot be read for now. */
    private fun ensureLoaded(): Boolean {
        if (_loaded.value) return true
        val content = try {
            if (file.isFile) parseFavoritePages(file.readText()) else FavoritePagesFile(emptyList(), damaged = false)
        } catch (e: IOException) {
            Timber.e(e, "Favourite pages not read")
            return false
        }
        if (content.damaged) {
            val aside = File(file.parentFile, "$DAMAGED_PREFIX${now()}")
            if (!file.renameTo(aside)) return false
            Timber.w("Damaged favourite pages kept in %s", aside.name)
        }
        _pages.value = content.pages
        _loaded.value = true
        if (content.damaged && content.pages.isNotEmpty()) write(content.pages)
        deleteLeftovers(content.pages)
        return true
    }

    /**
     * Images whose removal or saving was cut short. All images are kept next to a damaged file,
     * which may still name them.
     */
    private fun deleteLeftovers(pages: List<FavoritePage>) {
        val damaged = file.parentFile?.list().orEmpty().any { it.startsWith(DAMAGED_PREFIX) }
        val used = pages.mapTo(HashSet()) { imageFile(it).name }
        images.listFiles().orEmpty().forEach {
            val unused = when (it.extension) {
                "jpg" -> !damaged && it.name !in used
                "tmp" -> it.lastModified() < now() - STAGED_MAX_AGE_MILLIS
                else -> false
            }
            if (unused) it.delete()
        }
    }

    private fun write(pages: List<FavoritePage>) {
        val directory = file.parentFile ?: return
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("No directory for the favourite pages")
        writeAndReplaceAppOwnedFileAtomically(File(directory, "${file.name}.tmp"), file) { output ->
            output.write(serializeFavoritePages(pages).toByteArray(Charsets.UTF_8))
        }
    }

    companion object {
        private const val DAMAGED_PREFIX = "favorites.json.damaged-"
        private const val STAGED_MAX_AGE_MILLIS = 24L * 60L * 60L * 1000L

        @Volatile private var instance: FavoritePagesStore? = null

        /** The one store of the process; its file is read in the background from the first call. */
        fun get(context: Context): FavoritePagesStore = instance ?: synchronized(this) {
            instance ?: FavoritePagesStore(
                File(context.applicationContext.filesDir, "comics"),
                CoroutineScope(SupervisorJob() + Dispatchers.IO),
            ).also { instance = it }
        }
    }
}
