package com.aryan.reader.whitebear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import com.aryan.reader.pdf.ArchivePageWrapper
import com.aryan.reader.pdf.DummyTextPage
import com.aryan.reader.pdf.ReaderLink
import com.aryan.reader.pdf.ReaderPage
import com.awxkee.jxlcoder.JxlCoder
import com.awxkee.jxlcoder.PreferredColorConfig
import com.awxkee.jxlcoder.ScaleMode
import timber.log.Timber

/**
 * shiroikuma-custom: JPEG XL pages in comic archives (CBZ / CBR / CB7 / CBT) and OPDS streams.
 * Android has no JXL decoder of its own, so pages go through libjxl (awxkee/jxl-coder). A page is
 * recognised by its signature, not its name: libarchive extracts entries to `.img` files.
 */
object JxlImages {
    private const val TAG = "JxlImages"

    /** Bare codestream: FF 0A. */
    private val CODESTREAM = byteArrayOf(0xFF.toByte(), 0x0A)

    /** ISO BMFF container: the 12-byte `JXL ` signature box. */
    private val CONTAINER = byteArrayOf(
        0x00, 0x00, 0x00, 0x0C, 0x4A, 0x58, 0x4C, 0x20, 0x0D, 0x0A, 0x87.toByte(), 0x0A,
    )

    /** Longest signature: how many leading bytes [isJxl] needs to tell. */
    const val SIGNATURE_LENGTH = 12

    /** True when the first [length] bytes of [bytes] start a JPEG XL file. */
    fun isJxl(bytes: ByteArray, length: Int = bytes.size): Boolean {
        fun startsWith(signature: ByteArray) =
            length >= signature.size && signature.indices.all { bytes[it] == signature[it] }
        return startsWith(CODESTREAM) || startsWith(CONTAINER)
    }

    /** Width and height from the header, or null when the data is not readable JPEG XL. */
    fun size(bytes: ByteArray): Pair<Int, Int>? = try {
        JxlCoder.getSize(bytes)?.takeIf { it.width > 0 && it.height > 0 }?.let { it.width to it.height }
    } catch (t: Throwable) {
        // Throwable: a missing native library surfaces as an Error, not an Exception.
        Timber.tag(TAG).w(t, "JXL header unreadable")
        null
    }

    /** Decodes the whole image, scaled down to fit [maxWidth] × [maxHeight] when smaller. */
    fun decode(bytes: ByteArray, maxWidth: Int, maxHeight: Int, fullWidth: Int, fullHeight: Int): Bitmap? = try {
        if (maxWidth >= fullWidth && maxHeight >= fullHeight) {
            JxlCoder.decode(bytes, PreferredColorConfig.RGBA_8888)
        } else {
            JxlCoder.decodeSampled(bytes, maxWidth, maxHeight, PreferredColorConfig.RGBA_8888, ScaleMode.FIT)
        }
    } catch (t: Throwable) {
        Timber.tag(TAG).w(t, "JXL page not decoded")
        null
    }
}

/** The reader page for a comic image: JPEG XL through libjxl, everything else as before. */
fun comicPageFor(imageBytes: ByteArray): ReaderPage =
    if (JxlImages.isJxl(imageBytes)) JxlPageWrapper(imageBytes) else ArchivePageWrapper(imageBytes)

/**
 * A JPEG XL page. libjxl has no region decoder, so the page is decoded whole and kept while the
 * page is open: at the requested size when that is at most half the original (thumbnails, page
 * previews), otherwise at full resolution, so zooming in decodes once more at most.
 * A corrupt page renders blank, like a corrupt JPEG page; the rest of the album is unaffected.
 */
class JxlPageWrapper(private val bytes: ByteArray) : ReaderPage {
    private val size = JxlImages.size(bytes)
    private val originalWidth = size?.first ?: 1
    private val originalHeight = size?.second ?: 1

    private val lock = Any()
    private var decoded: Bitmap? = null
    private var decodeFailed = false
    private var closed = false

    override suspend fun getPageWidthPoint() = originalWidth
    override suspend fun getPageHeightPoint() = originalHeight
    override suspend fun getPageRotation() = 0

    /** A decoded bitmap at least as large as [drawWidth] × [drawHeight] (capped at the original). */
    private fun sourceFor(drawWidth: Int, drawHeight: Int): Bitmap? {
        if (size == null || closed || decodeFailed) return null
        val neededWidth = minOf(drawWidth, originalWidth)
        val neededHeight = minOf(drawHeight, originalHeight)
        decoded?.let { current ->
            if (!current.isRecycled && current.width >= neededWidth * 0.95f && current.height >= neededHeight * 0.95f) {
                return current
            }
        }
        val small = neededWidth * 2 <= originalWidth && neededHeight * 2 <= originalHeight
        val bitmap = if (small) {
            JxlImages.decode(bytes, neededWidth, neededHeight, originalWidth, originalHeight)
        } else {
            JxlImages.decode(bytes, originalWidth, originalHeight, originalWidth, originalHeight)
        }
        if (bitmap == null) {
            decodeFailed = true
            return null
        }
        decoded?.recycle()
        decoded = bitmap
        return bitmap
    }

    override suspend fun renderPageBitmap(bitmap: Bitmap, startX: Int, startY: Int, drawSizeX: Int, drawSizeY: Int, renderAnnot: Boolean) {
        if (drawSizeX <= 0 || drawSizeY <= 0) return
        synchronized(lock) {
            val source = sourceFor(drawSizeX, drawSizeY) ?: return
            // The page occupies (startX, startY, drawSizeX × drawSizeY) in the target bitmap; the
            // canvas clips what falls outside the tile.
            val dest = RectF(
                startX.toFloat(),
                startY.toFloat(),
                (startX + drawSizeX).toFloat(),
                (startY + drawSizeY).toFloat(),
            )
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            Canvas(bitmap).drawBitmap(source, null, dest, paint)
        }
    }

    override suspend fun mapRectToDevice(startX: Int, startY: Int, sizeX: Int, sizeY: Int, rotate: Int, coords: RectF): Rect {
        val scaleX = sizeX.toFloat() / originalWidth
        val scaleY = sizeY.toFloat() / originalHeight
        return Rect(
            (startX + coords.left * scaleX).toInt(),
            (startY + coords.top * scaleY).toInt(),
            (startX + coords.right * scaleX).toInt(),
            (startY + coords.bottom * scaleY).toInt(),
        )
    }

    override suspend fun mapDeviceCoordsToPage(startX: Int, startY: Int, sizeX: Int, sizeY: Int, rotate: Int, deviceX: Int, deviceY: Int): PointF {
        val scaleX = sizeX.toFloat() / originalWidth
        val scaleY = sizeY.toFloat() / originalHeight
        return PointF((deviceX - startX) / scaleX, (deviceY - startY) / scaleY)
    }

    override suspend fun openTextPage() = DummyTextPage()
    override suspend fun getLinks() = emptyList<ReaderLink>()
    override fun getNativePointer() = 0L

    override fun close() {
        synchronized(lock) {
            closed = true
            decoded?.recycle()
            decoded = null
        }
    }
}
