package com.aryan.reader.comics.panels

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.aryan.reader.pdf.ArchivePageWrapper
import com.aryan.reader.pdf.ReaderDocument
import com.aryan.reader.pdf.safePdfBitmapRenderScale
import com.aryan.reader.whitebear.JxlPageWrapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A page ready to be shown; [bitmap] is null when it could not be read. */
internal class PanelPage(
    val index: Int,
    val bitmap: Bitmap?,
    /** The finest useful scale of a crop, in pixels per pixel of [bitmap]: the scan itself, or no limit for a PDF. */
    val maxDetail: Float,
) {
    val image: ImageBitmap? = bitmap?.asImageBitmap()
    val width: Float = bitmap?.width?.toFloat() ?: 700f
    val height: Float = bitmap?.height?.toFloat() ?: 1000f
}

/** A finer rendering of a part of a page, covering [area] in the pixels of the page bitmap. */
internal class PanelCrop(val page: PanelPage, val image: ImageBitmap, val area: PanelRect, val scale: Float)

/** Renders pages and finds their panels, keeping the neighbours of the current page ready. Call it on the main thread. */
internal class PanelPageLoader(
    private val document: ReaderDocument,
    private val scope: CoroutineScope,
    screenPixels: Long,
) {
    // About one and a half screens in each direction, within a sane memory use.
    private val pagePixels = (screenPixels * 2.25).coerceIn(2_000_000.0, 10_000_000.0)
    private val requests = HashMap<Int, Deferred<PanelPage>>()
    private val panelCache = ConcurrentHashMap<Pair<Int, Boolean>, List<PanelRect>>()
    private val renderGate = Mutex()

    fun request(index: Int, rightToLeft: Boolean): Deferred<PanelPage> = requests.getOrPut(index) {
        scope.async {
            val page = renderGate.withLock { render(index).also { panels(it, rightToLeft) } }
            // A failure is not remembered: a streamed page may come through the next time.
            if (page.bitmap == null) requests.remove(index)
            page
        }
    }

    /** Forgets the pages away from [center]. */
    fun retainAround(center: Int) {
        val iterator = requests.entries.iterator()
        while (iterator.hasNext()) {
            val (index, request) = iterator.next()
            if (index !in center - 1..center + 1) {
                request.cancel()
                iterator.remove()
            }
        }
    }

    suspend fun panels(page: PanelPage, rightToLeft: Boolean): List<PanelRect> {
        val bitmap = page.bitmap ?: return emptyList()
        val key = page.index to rightToLeft
        panelCache[key]?.let { return it }
        val found = withContext(Dispatchers.Default) {
            try {
                val start = SystemClock.elapsedRealtime()
                detect(bitmap, rightToLeft).also {
                    Timber.tag(TAG).d("Page ${page.index}: ${it.size} panels in ${SystemClock.elapsedRealtime() - start} ms")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Timber.tag(TAG).w(t, "Panel detection failed on page ${page.index}")
                emptyList()
            }
        }
        panelCache[key] = found
        return found
    }

    private suspend fun render(index: Int): PanelPage = withContext(Dispatchers.IO) {
        try {
            document.openPage(index)?.use { source ->
                val width = source.getPageWidthPoint()
                val height = source.getPageHeightPoint()
                // An unreadable image reports a size of 1 x 1.
                if (width <= 1 || height <= 1) return@use null
                val isScan = source is ArchivePageWrapper || source is JxlPageWrapper
                var scale = sqrt(pagePixels / (width.toDouble() * height)).toFloat()
                if (isScan) scale = min(scale, 1f)
                scale = safePdfBitmapRenderScale(width.toFloat(), height.toFloat(), scale)
                val bitmapWidth = (width * scale).roundToInt().coerceAtLeast(1)
                val bitmapHeight = (height * scale).roundToInt().coerceAtLeast(1)
                val bitmap = createBitmap(bitmapWidth, bitmapHeight)
                bitmap.eraseColor(Color.WHITE)
                source.renderPageBitmap(bitmap, 0, 0, bitmapWidth, bitmapHeight, true)
                bitmap.setHasMipMap(true)
                bitmap.prepareToDraw()
                PanelPage(index, bitmap, if (isScan) width.toFloat() / bitmapWidth else Float.MAX_VALUE)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Failed to render page $index")
            null
        } ?: PanelPage(index, null, 1f)
    }

    /** Renders [area] (in pixels of the page bitmap) at [scale] times the size it has in the page bitmap. */
    suspend fun crop(page: PanelPage, area: PanelRect, scale: Float): PanelCrop? = withContext(Dispatchers.IO) {
        try {
            document.openPage(page.index)?.use { source ->
                val safeScale = safePdfBitmapRenderScale(area.width, area.height, scale)
                val left = floor(area.left * safeScale).toInt()
                val top = floor(area.top * safeScale).toInt()
                val width = ceil(area.right * safeScale).toInt() - left
                val height = ceil(area.bottom * safeScale).toInt() - top
                if (width <= 0 || height <= 0) return@use null
                val bitmap = createBitmap(width, height)
                bitmap.eraseColor(Color.WHITE)
                source.renderPageBitmap(
                    bitmap = bitmap,
                    startX = -left,
                    startY = -top,
                    drawSizeX = (page.width * safeScale).roundToInt(),
                    drawSizeY = (page.height * safeScale).roundToInt(),
                    renderAnnot = true,
                )
                bitmap.prepareToDraw()
                val covered = PanelRect(
                    left / safeScale,
                    top / safeScale,
                    (left + width) / safeScale,
                    (top + height) / safeScale,
                )
                PanelCrop(page, bitmap.asImageBitmap(), covered, safeScale)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Timber.tag(TAG).w(t, "Failed to sharpen page ${page.index}")
            null
        }
    }

    private fun detect(page: Bitmap, rightToLeft: Boolean): List<PanelRect> {
        // Halving first keeps thin gutters and borders, which one big reduction would skip.
        var bitmap = page
        fun shrinkTo(width: Int, height: Int) {
            val smaller = bitmap.scale(max(width, 1), max(height, 1))
            if (bitmap !== page && bitmap !== smaller) bitmap.recycle()
            bitmap = smaller
        }
        while (max(bitmap.width, bitmap.height) >= 2 * DETECTION_SIDE) shrinkTo(bitmap.width / 2, bitmap.height / 2)
        val side = max(bitmap.width, bitmap.height)
        if (side > DETECTION_SIDE) {
            val factor = DETECTION_SIDE.toFloat() / side
            shrinkTo((bitmap.width * factor).roundToInt(), (bitmap.height * factor).roundToInt())
        }
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        if (bitmap !== page) bitmap.recycle()
        return PanelDetector.detect(pixels, width, height, rightToLeft)
            .map {
                PanelRect(
                    it.left.coerceIn(0f, 1f),
                    it.top.coerceIn(0f, 1f),
                    it.right.coerceIn(0f, 1f),
                    it.bottom.coerceIn(0f, 1f),
                )
            }
            .filter { it.width > 0.01f && it.height > 0.01f }
    }

    private companion object {
        const val TAG = "PanelReader"
        const val DETECTION_SIDE = 1000
    }
}
