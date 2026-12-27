package com.aryan.reader.comics.paper

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.aryan.reader.pdf.OpdsStreamDocumentWrapper
import com.aryan.reader.pdf.ReaderDocument
import com.aryan.reader.pdf.SETTINGS_PREFS_NAME
import com.aryan.reader.shared.ReaderTheme
import com.aryan.reader.shared.pdf.PdfReverseColorMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.abs

/** What the reader paints around the pages of a comic; null leaves it the reader's usual background. */
internal val LocalComicPaper = compositionLocalOf<ComicPaper?> { null }

/** Whether comics are read on a background of the colour of their pages. Every instance shares the value. */
internal class ComicPaperStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(SETTINGS_PREFS_NAME, Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = shared ?: prefs.getBoolean(KEY, true)
        set(value) {
            prefs.edit { putBoolean(KEY, value) }
            shared = value
        }

    companion object {
        private const val KEY = "comics_paper_background"
        private var shared by mutableStateOf<Boolean?>(null)

        /** Reads the choice again, after a backup has replaced it. */
        fun reload() {
            shared = null
        }
    }
}

/** The paper of the pages measured so far. Pages are those the reader displays; [filePage] finds them in the file. */
@Stable
internal class ComicPaper(
    private val pages: Map<Int, PagePaper>,
    private val filePage: (Int) -> Int,
    private val themed: (Color) -> Color,
) {
    private val album by derivedStateOf { albumPaper(pages.values) }

    /** Behind and around [displayPage]. */
    fun background(displayPage: Int): Color? =
        (pages[filePage(displayPage)]?.whole ?: album)?.let { themed(Color(it)) }

    /** Between [displayPage] and the next one: from the paper of the one to the paper of the other. */
    fun gap(displayPage: Int): Brush? {
        val above = pages[filePage(displayPage)]
        val below = pages[filePage(displayPage + 1)]
        val from = above?.let { it.bottom ?: album ?: it.bottomDrawing }
        val to = below?.let { it.top ?: album ?: it.topDrawing }
        val start = from ?: album ?: to ?: return null
        return Brush.verticalGradient(listOf(themed(Color(start)), themed(Color(to ?: start))))
    }
}

/**
 * The paper of the comic shown, or null when it isn't one or the reader's theme can't be followed.
 * Only the pages around the one read are measured, from small pictures and off the main thread.
 */
@Composable
internal fun rememberComicPaper(
    enabled: Boolean,
    document: ReaderDocument?,
    bookId: String?,
    pageCount: Int,
    page: Int,
    theme: ReaderTheme,
    reverseMode: PdfReverseColorMode,
    filePage: (Int) -> Int,
): ComicPaper? {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { ComicPaperStore(context) }
    val themed = remember(theme, reverseMode) { themedPaper(theme, reverseMode) }
    val pages = remember(bookId, pageCount) { mutableStateMapOf<Int, PagePaper>() }
    val active = enabled && store.enabled && themed != null
    val current by rememberUpdatedState(filePage(page))
    val toFilePage by rememberUpdatedState(filePage)
    LaunchedEffect(document, pages, active) {
        if (!active || document == null || pageCount <= 0) return@LaunchedEffect
        // Over the network, only what the reader is about to show anyway.
        val reach = if (document is OpdsStreamDocumentWrapper) 1 else REACH
        val failed = mutableSetOf<Int>()
        snapshotFlow { current }.conflate().collect { center ->
            val around = (center - reach..center + reach).filter { it in 0 until pageCount }.sortedBy { abs(it - center) }
            for (index in around) {
                if (current != center) break
                if (index in pages || index in failed) continue
                val paper = measure(document, index)
                if (paper == null) failed += index else pages[index] = paper
            }
        }
    }
    return remember(pages, themed, active) {
        if (active && themed != null) ComicPaper(pages, { toFilePage(it) }, themed) else null
    }
}

private suspend fun measure(document: ReaderDocument, page: Int): PagePaper? = withContext(Dispatchers.IO) {
    var picture: Bitmap? = null
    try {
        picture = document.renderPageThumbnail(page, THUMBNAIL_WIDTH)
        picture?.let {
            val pixels = IntArray(it.width * it.height)
            it.getPixels(pixels, 0, it.width, 0, 0, it.width, it.height)
            measurePagePaper(pixels, it.width, it.height)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.w(e, "No paper colour for page $page")
        null
    } finally {
        picture?.recycle()
    }
}

/** What the reader's colour theme makes of a colour of the page, or null when only its bitmaps know. */
internal fun themedPaper(theme: ReaderTheme, reverseMode: PdfReverseColorMode): ((Color) -> Color)? = when (theme.id) {
    "no_theme", "system" -> { color -> color }
    "reverse" -> if (reverseMode != PdfReverseColorMode.RGB) null else { color ->
        Color(1f - color.red, 1f - color.green, 1f - color.blue)
    }
    else -> if (!theme.backgroundColor.isSpecified || !theme.textColor.isSpecified) null else { color ->
        // The pages' own colour matrix: ink turns into the text colour, paper into the background.
        val light = 0.2126f * color.red + 0.7152f * color.green + 0.0722f * color.blue
        fun mix(ink: Float, paper: Float) = (ink + (paper - ink) * light).coerceIn(0f, 1f)
        Color(
            mix(theme.textColor.red, theme.backgroundColor.red),
            mix(theme.textColor.green, theme.backgroundColor.green),
            mix(theme.textColor.blue, theme.backgroundColor.blue),
        )
    }
}

private const val REACH = 3
private const val THUMBNAIL_WIDTH = 96
