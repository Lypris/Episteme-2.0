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

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.createBitmap
import com.aryan.reader.pdf.PdfDocumentWrapper
import com.aryan.reader.pdf.ReaderDocument
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

private const val SAVED_WIDTH_PX = 900
private const val SAVED_QUALITY = 85

/**
 * [page] at [widthPx], twice that for a double-page scan; null when it cannot be read. The bitmap
 * belongs to the caller. To be called off the main thread.
 */
internal suspend fun renderPageImage(document: ReaderDocument, page: Int, widthPx: Int): Bitmap? = try {
    if (document is PdfDocumentWrapper) {
        // One lock on Pdfium instead of one per call.
        document.renderPageThumbnail(page, widthPx)
    } else {
        document.openPage(page)?.use { opened ->
            val width = opened.getPageWidthPoint()
            val height = opened.getPageHeightPoint()
            // An unreadable image reports a size of 1 x 1.
            if (width <= 1 || height <= 1) return@use null
            val target = (if (width > height) widthPx * 2 else widthPx).coerceIn(1, width)
            val targetHeight = (target.toFloat() * height / width).roundToInt().coerceAtLeast(1)
            createBitmap(target, targetHeight).also {
                it.eraseColor(Color.WHITE)
                opened.renderPageBitmap(it, 0, 0, target, targetHeight, false)
            }
        }
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Timber.w(e, "Page %d not rendered", page)
    null
} catch (e: OutOfMemoryError) {
    Timber.w(e, "Page %d too large to render", page)
    null
}

/** Saves [page] into [target]; its width / height, or null when nothing was saved. */
internal suspend fun saveFavoritePageJpeg(document: ReaderDocument, page: Int, target: File): Float? {
    val bitmap = renderPageImage(document, page, SAVED_WIDTH_PX) ?: return null
    return try {
        val saved = FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.JPEG, SAVED_QUALITY, it) }
        if (saved) bitmap.width.toFloat() / bitmap.height else null
    } finally {
        bitmap.recycle()
    }
}
