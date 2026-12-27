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
package com.aryan.reader.comics

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import com.aryan.reader.comics.paper.ComicPaperStore
import com.aryan.reader.comics.favorites.FavoritePageToggle
import com.aryan.reader.comics.favorites.FavoritePagesStore
import com.aryan.reader.comics.favorites.MosaicButton
import com.aryan.reader.comics.favorites.PageMosaicOverlay
import com.aryan.reader.comics.finish.AlbumFinishedSheet
import com.aryan.reader.comics.finish.AlbumRatingsStore
import com.aryan.reader.comics.finish.missingFollowing
import com.aryan.reader.comics.finish.missingLabel
import com.aryan.reader.comics.image.ComicImageButton
import com.aryan.reader.comics.image.ComicImageSheet
import com.aryan.reader.comics.journal.ReadingJournalStore
import com.aryan.reader.comics.panels.PanelReaderButton
import com.aryan.reader.comics.panels.PanelReaderOverlay
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.discovery.AlbumDetailSheet
import com.aryan.reader.discovery.DiscoveryViewModel
import com.aryan.reader.discovery.SeriesCompletion
import com.aryan.reader.discovery.SeriesGap
import com.aryan.reader.discovery.seriesOf
import com.aryan.reader.pdf.ReaderDocument
import com.aryan.reader.pdf.data.VirtualPage

internal enum class ComicOverlay { NONE, PANELS, MOSAIC, IMAGE, FINISHED }

/** What the comic reader shows over its pages. Page numbers are those of the file, 0-based. */
@Stable
internal class ComicReaderState {
    var overlay by mutableStateOf(ComicOverlay.NONE)

    /** The following album of the series, when the library has it. */
    var next by mutableStateOf<RecentFileItem?>(null)

    /** The page a step back with the commands in its margin; null when the reader keeps its bars. */
    var margin by mutableStateOf<com.aryan.reader.comics.margin.ComicMarginStep?>(null)

    /** The tool sheet opened from the margin. */
    var toolsOpen by mutableStateOf(false)

    /** How many of the end-of-album buttons are shown. */
    var albumButtons by androidx.compose.runtime.mutableIntStateOf(0)

    /** The panel by panel reading was on when the album ended: the next one opens in it. */
    var finishedInPanels = false

    fun finish() {
        finishedInPanels = overlay == ComicOverlay.PANELS
        overlay = ComicOverlay.FINISHED
    }

    companion object {
        /** The album being opened from the end of another one read panel by panel. */
        var openInPanels: String? = null
    }
}

/** The page of the file behind a page of the reader, or the closest one before a page added by the user. */
internal fun comicFilePage(displayPage: Int, pages: List<VirtualPage>): Int =
    if (pages.isEmpty()) displayPage.coerceAtLeast(0)
    else (displayPage.coerceIn(0, pages.lastIndex) downTo 0).firstNotNullOfOrNull { (pages[it] as? VirtualPage.PdfPage)?.pdfIndex } ?: 0

/** Where the reader shows a page of the file. */
internal fun comicDisplayPage(filePage: Int, pages: List<VirtualPage>): Int =
    if (pages.isEmpty()) filePage
    else pages.indexOfFirst { it is VirtualPage.PdfPage && it.pdfIndex == filePage }.coerceAtLeast(0)

/** The comic tools of the reader's bottom bar. */
@Composable
internal fun ComicReaderTools(
    state: ComicReaderState,
    document: ReaderDocument?,
    bookId: String?,
    book: RecentFileItem?,
    filePage: Int,
    filter: State<ColorFilter?>,
) {
    PanelReaderButton(active = state.overlay == ComicOverlay.PANELS) { state.overlay = ComicOverlay.PANELS }
    MosaicButton(onClick = { state.overlay = ComicOverlay.MOSAIC })
    FavoritePageToggle(document, bookId, filePage, book)
    ComicImageButton(active = filter.value != null) { state.overlay = ComicOverlay.IMAGE }
}

/** The full-screen comic views and sheets, drawn over the reader and its bars. */
@Composable
internal fun ComicReaderOverlays(
    state: ComicReaderState,
    document: ReaderDocument?,
    bookId: String?,
    book: RecentFileItem?,
    library: List<RecentFileItem>,
    filePage: Int,
    filePageCount: Int,
    pageAspectRatios: List<Float>,
    filter: State<ColorFilter?>,
    onGoToPage: (Int) -> Unit,
    onOpenNext: (RecentFileItem) -> Unit,
    onMarkRead: () -> Unit,
    onOpenBook: (RecentFileItem) -> Unit,
) {
    LaunchedEffect(bookId) {
        state.finishedInPanels = false
        state.overlay = if (bookId != null && ComicReaderState.openInPanels == bookId) ComicOverlay.PANELS else ComicOverlay.NONE
        if (bookId != null) ComicReaderState.openInPanels = null
    }
    if (document == null || bookId == null || filePageCount <= 0) return
    when (state.overlay) {
        ComicOverlay.NONE -> Unit
        ComicOverlay.PANELS -> PanelReaderOverlay(
            document = document,
            bookId = bookId,
            pageCount = filePageCount,
            initialPage = filePage,
            colorFilter = filter.value,
            onPageChanged = onGoToPage,
            onExit = { page ->
                onGoToPage(page)
                state.overlay = ComicOverlay.NONE
            },
            onFinished = state::finish,
            modifier = Modifier.fillMaxSize(),
        )
        ComicOverlay.MOSAIC -> PageMosaicOverlay(
            document = document,
            bookId = bookId,
            pageCount = filePageCount,
            currentPage = filePage,
            onSelectPage = { page ->
                onGoToPage(page)
                state.overlay = ComicOverlay.NONE
            },
            onDismiss = { state.overlay = ComicOverlay.NONE },
            modifier = Modifier.fillMaxSize(),
            book = book,
            pageAspectRatios = pageAspectRatios,
            colorFilter = filter.value,
        )
        ComicOverlay.IMAGE -> ComicImageSheet(bookId, onDismiss = { state.overlay = ComicOverlay.NONE })
        ComicOverlay.FINISHED -> if (book == null) state.overlay = ComicOverlay.NONE else FinishedAlbum(
            state, book, library, onGoToPage, onOpenNext, onMarkRead, onOpenBook,
        )
    }
}

@Composable
private fun FinishedAlbum(
    state: ComicReaderState,
    book: RecentFileItem,
    library: List<RecentFileItem>,
    onGoToPage: (Int) -> Unit,
    onOpenNext: (RecentFileItem) -> Unit,
    onMarkRead: () -> Unit,
    onOpenBook: (RecentFileItem) -> Unit,
) {
    val discovery: DiscoveryViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    LaunchedEffect(library) { discovery.updateBooks(library) }
    val next = state.next
    val missing by produceState<SeriesGap?>(null, book.bookId, next?.bookId) {
        val series = seriesOf(book) ?: return@produceState
        discovery.seriesCompletion(series).collect {
            value = (it as? SeriesCompletion.Known)?.let { known -> missingFollowing(book, next, known.gaps) }
        }
    }
    var showMissing by remember { mutableStateOf(false) }
    val inPanels = state.finishedInPanels
    fun close() {
        state.finishedInPanels = false
        state.overlay = ComicOverlay.NONE
    }
    AlbumFinishedSheet(
        book = book,
        next = next,
        missingNext = missing?.let(::missingLabel),
        isFinished = (book.progressPercentage ?: 0f) >= com.aryan.reader.shared.READ_COMPLETE_PERCENT,
        onOpenNext = {
            close()
            if (next != null) {
                if (inPanels) ComicReaderState.openInPanels = next.bookId
                onOpenNext(next)
            }
        },
        onMarkRead = onMarkRead,
        onRestart = {
            onGoToPage(0)
            close()
            if (inPanels) state.overlay = ComicOverlay.PANELS
        },
        onShowMissing = {
            missing?.let {
                discovery.selectAlbum(it.album)
                showMissing = true
            }
        },
        onDismiss = ::close,
    )
    if (showMissing) AlbumDetailSheet(discovery, onOpenBook)
}

/** Tells when the reader pulls past the last page of an album. */
internal class EndOfAlbumScroll(
    private val thresholdPx: Float,
    private val atEnd: () -> Boolean,
    private val rightToLeft: () -> Boolean,
    private val onEnd: () -> Unit,
) : NestedScrollConnection {
    private var pulled = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || !atEnd()) {
            pulled = 0f
            return Offset.Zero
        }
        val forward = if (rightToLeft()) available.x else -available.x
        pulled = (pulled + forward).coerceAtLeast(0f)
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        val ended = pulled >= thresholdPx
        pulled = 0f
        if (ended) onEnd()
        return Velocity.Zero
    }
}

/** Reads the comic files again after a backup has replaced them. */
internal fun reloadComicStores(context: Context) {
    FavoritePagesStore.get(context).reload()
    ReadingJournalStore.get(context).reload()
    AlbumRatingsStore.get(context).reload()
    ComicPaperStore.reload()
}
