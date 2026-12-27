package com.aryan.reader.whitebear

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import com.aryan.reader.data.COVER_CACHE_DIR
import com.aryan.reader.data.GENERATED_COVER_JPEG_QUALITY
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Rewrites the PNG covers of the cover cache as JPEG.
 *
 * Covers were saved as PNG before 1.0.60, and an embedded PNG cover still is: some 780 KB and 9 ms
 * to decode each, against 140 KB and 3 ms, which is felt when scrolling a library of comics.
 *
 * The JPEG takes the place of the PNG under the same name. Every decoder reads the content, not the
 * extension, so no row of the library changes and an interrupted pass needs no repair.
 */
internal object CoverCacheCompactor {
    private const val PREFS = "whitebear_cover_cache"
    private const val KEY_DONE_UNTIL = "png_compacted_until"
    private const val TEMP_SUFFIX = ".tmp"
    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    /** Compacts what arrived since the last complete pass, at background priority. */
    suspend fun run(context: Context): Int = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val startedAt = System.currentTimeMillis()
        val thread = Process.myTid()
        val priority = Process.getThreadPriority(thread)
        val compacted = try {
            Process.setThreadPriority(thread, Process.THREAD_PRIORITY_BACKGROUND)
            compact(File(context.filesDir, COVER_CACHE_DIR), prefs.getLong(KEY_DONE_UNTIL, 0L)) { isActive }
        } finally {
            Process.setThreadPriority(thread, priority)
        }
        ensureActive()
        prefs.edit().putLong(KEY_DONE_UNTIL, startedAt).apply()
        compacted
    }

    /** Returns how many covers dated [since] or later were rewritten. */
    fun compact(directory: File, since: Long, keepGoing: () -> Boolean = { true }): Int {
        var compacted = 0
        for (file in directory.listFiles().orEmpty()) {
            if (file.lastModified() < since || !file.isPng()) continue
            if (!keepGoing()) break
            if (rewrite(file)) compacted++
        }
        return compacted
    }

    private fun rewrite(file: File): Boolean {
        val temp = File(file.path + TEMP_SUFFIX)
        var bitmap: Bitmap? = null
        return try {
            bitmap = BitmapFactory.decodeFile(file.path)?.takeIf { it.isOpaque() } ?: return false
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

    /** JPEG has no transparency. The pixels decide: our PNGs all carry an alpha channel, nearly always a full one. */
    private fun Bitmap.isOpaque(): Boolean {
        val row = IntArray(width)
        for (y in 0 until height) {
            getPixels(row, 0, width, 0, y, width, 1)
            if (row.any { it ushr 24 != 0xFF }) return false
        }
        return true
    }
}
