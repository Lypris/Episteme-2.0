package com.aryan.reader.comics.image

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import com.aryan.reader.pdf.SETTINGS_PREFS_NAME

/**
 * The image adjustments of each album, and the ones of every album without its own. All instances share the same
 * observable values: what the sheet changes is seen at once by whoever reads them in a composition.
 */
internal class ComicImageAdjustmentsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(SETTINGS_PREFS_NAME, Context.MODE_PRIVATE)

    /** The adjustments of [bookId] alone, or null when it follows the default. */
    fun forBook(bookId: String): ComicImageAdjustments? = read(BOOK + bookId)

    fun default(): ComicImageAdjustments = read(DEFAULT) ?: ComicImageAdjustments()

    /** What to draw [bookId] with. */
    fun effective(bookId: String?): ComicImageAdjustments = bookId?.let(::forBook) ?: default()

    /** Null follows the default again. */
    fun setForBook(bookId: String, adjustments: ComicImageAdjustments?) {
        // Neutral values are only worth keeping against a default that is not.
        write(BOOK + bookId, adjustments?.takeUnless { it.isNeutral && default().isNeutral })
    }

    fun setDefault(adjustments: ComicImageAdjustments) = write(DEFAULT, adjustments.takeUnless { it.isNeutral })

    /** Shows [adjustments] without saving them, while a slider moves; null for [bookId] means every album. */
    fun preview(bookId: String?, adjustments: ComicImageAdjustments) {
        drafts[if (bookId == null) DEFAULT else BOOK + bookId] = adjustments
    }

    private fun read(key: String): ComicImageAdjustments? {
        revision
        return drafts[key] ?: ComicImageAdjustments.decode(prefs.getString(key, null))
    }

    private fun write(key: String, adjustments: ComicImageAdjustments?) {
        prefs.edit { if (adjustments == null) remove(key) else putString(key, adjustments.encode()) }
        drafts.remove(key)
        revision++
    }

    private companion object {
        const val DEFAULT = "comics_image_default"
        const val BOOK = "comics_image_book_"
        val drafts = mutableStateMapOf<String, ComicImageAdjustments>()
        var revision by mutableIntStateOf(0)
    }
}

/** The filter for the pages of [bookId], null when there is nothing to change. Follows the sheet live. */
@Composable
internal fun rememberComicImageFilter(bookId: String?, enabled: Boolean = true): State<ColorFilter?> {
    val context = LocalContext.current
    val store = remember(context) { ComicImageAdjustmentsStore(context) }
    return remember(store, bookId, enabled) {
        val adjustments = derivedStateOf { if (enabled) store.effective(bookId) else ComicImageAdjustments() }
        derivedStateOf { adjustments.value.toColorFilter() }
    }
}

/** Applies [filter] to everything the content draws. */
fun Modifier.comicImageAdjustments(filter: ColorFilter?): Modifier =
    if (filter == null) this else graphicsLayer { colorFilter = filter }

/** The same with a filter read while drawing: a moving slider then recomposes nothing. */
internal fun Modifier.comicImageAdjustments(filter: State<ColorFilter?>): Modifier =
    graphicsLayer { colorFilter = filter.value }
