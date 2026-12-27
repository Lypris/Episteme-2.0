package com.aryan.reader.whitebear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import androidx.core.net.toUri
import com.aryan.reader.ContentThumbnailGenerator
import com.aryan.reader.data.COVER_CACHE_DIR
import com.aryan.reader.data.GENERATED_COVER_JPEG_QUALITY
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.data.RecentFilesRepository
import com.aryan.reader.data.onWhite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Clears the cover cache of its PNG covers, in favour of JPEG.
 *
 * Covers were saved as PNG before 1.0.60, and a restored backup brings them back: some 780 KB and
 * 9 ms to decode each, against 140 KB and 3 ms, which adds up when scrolling a library of comics.
 *
 * A book of a linked folder has its cover drawn again from its file, sharper than the old one. A
 * cover that cannot be drawn again (book moved, folder closed) is rewritten under the same name:
 * every decoder reads the content, not the extension. Either way the PNG goes last, so no book is
 * ever without a cover and an interrupted pass resumes at the next start.
 */
internal object CoverCacheCompactor {
    private const val PREFS = "whitebear_cover_cache"
    private const val KEY_DONE_UNTIL = "png_compacted_until"
    private const val TEMP_SUFFIX = ".tmp"
    private const val REDRAW_BATCH = 20
    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    /** Handles what arrived since the last complete pass, at background priority. */
    suspend fun run(context: Context, repository: RecentFilesRepository) = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val directory = File(context.filesDir, COVER_CACHE_DIR)
        val since = prefs.getLong(KEY_DONE_UNTIL, 0L)
        val startedAt = System.currentTimeMillis()
        val generator = ContentThumbnailGenerator(context)
        val redrawn = redraw(directory, since, repository) { inBackground { generator.generate(it) } }
        val rewritten = inBackground { compact(directory, since) { isActive } }
        ensureActive()
        prefs.edit().putLong(KEY_DONE_UNTIL, startedAt).apply()
        if (redrawn + rewritten > 0) Timber.i("PNG covers gone: $redrawn drawn again, $rewritten rewritten")
    }

    /** The thread goes back to its pool, so it gets its own priority back. */
    private inline fun <T> inBackground(work: () -> T): T {
        val thread = Process.myTid()
        val priority = Process.getThreadPriority(thread)
        Process.setThreadPriority(thread, Process.THREAD_PRIORITY_BACKGROUND)
        try {
            return work()
        } finally {
            Process.setThreadPriority(thread, priority)
        }
    }

    /** Returns how many books got a new cover from [draw] in place of a PNG dated [since] or later. */
    suspend fun redraw(
        directory: File,
        since: Long,
        repository: RecentFilesRepository,
        draw: suspend (RecentFileItem) -> Bitmap?,
    ): Int {
        var redrawn = 0
        for (batch in repository.folderBooksShowing(pngsSince(directory, since)).chunked(REDRAW_BATCH)) {
            val newPaths = mutableMapOf<RecentFileItem, String>()
            for (item in batch) {
                currentCoroutineContext().ensureActive()
                val uri = item.uriString?.toUri() ?: continue
                val cover = try {
                    draw(item)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.w(e, "Cover not drawn again: ${item.bookId}")
                    null
                } catch (e: OutOfMemoryError) {
                    Timber.w(e, "Cover too large to draw again: ${item.bookId}")
                    null
                } ?: continue
                try {
                    repository.saveCoverToCache(cover, uri)?.let { newPaths[item] = it }
                } finally {
                    cover.recycle()
                }
            }
            redrawn += repository.replaceCovers(newPaths)
        }
        return redrawn
    }

    private fun pngsSince(directory: File, since: Long): List<File> =
        directory.listFiles().orEmpty().filter { it.lastModified() >= since && it.isPng() }

    /** Returns how many covers dated [since] or later were rewritten. */
    fun compact(directory: File, since: Long, keepGoing: () -> Boolean = { true }): Int {
        var compacted = 0
        for (file in pngsSince(directory, since)) {
            if (!keepGoing()) break
            if (rewrite(file)) compacted++
        }
        return compacted
    }

    private fun rewrite(file: File): Boolean {
        val temp = File(file.path + TEMP_SUFFIX)
        var bitmap: Bitmap? = null
        return try {
            val png = file.readBytes()
            val decoded = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return false
            bitmap = decoded.onWhite()
            decoded.recycle()
            val written = temp.outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.JPEG, GENERATED_COVER_JPEG_QUALITY, it)
            }
            if (!written || temp.length() >= file.length()) return false
            temp.setLastModified(file.lastModified())
            // Gone meanwhile: the cover was replaced, under another name.
            if (!file.isFile) return false
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (e: Exception) {
            Timber.w(e, "Cover left as it is: ${file.name}")
            false
        } catch (e: OutOfMemoryError) {
            Timber.w(e, "Cover too large to rewrite: ${file.name}")
            false
        } finally {
            bitmap?.recycle()
            temp.delete()
        }
    }

    private fun File.isPng(): Boolean = runCatching {
        inputStream().use { input ->
            val head = ByteArray(PNG_SIGNATURE.size)
            input.read(head) == head.size && head.contentEquals(PNG_SIGNATURE)
        }
    }.getOrDefault(false)
}
