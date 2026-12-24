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
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aryan.reader.R
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.pdf.ReaderDocument
import com.aryan.reader.shared.ui.rememberReaderMotionPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val MOSAIC_GAP = 10.dp
private val MOSAIC_LABEL_HEIGHT = 28.dp
private const val MOSAIC_PAGE_RATIO = 0.72f

/** From this width / height on, a page is a double-page scan. */
private const val DOUBLE_PAGE_RATIO = 1.05f
private const val MAX_THUMBNAIL_WIDTH_PX = 480

/**
 * All the pages of the album at a glance, over the reader: a tap goes to a page, its star makes it a
 * favourite. [book] gives the captions of new favourites; [pageAspectRatios] (width / height), when
 * they have been measured, places the double pages at once instead of when they are first drawn.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageMosaicOverlay(
    document: ReaderDocument,
    bookId: String,
    pageCount: Int,
    currentPage: Int,
    onSelectPage: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    book: RecentFileItem? = null,
    pageAspectRatios: List<Float> = emptyList(),
    colorFilter: ColorFilter? = null,
) {
    BackHandler(onBack = onDismiss)
    val store = rememberFavoritePagesStore()
    val favorites by store.pages.collectAsStateWithLifecycle()
    val starred = remember(favorites, bookId) {
        favorites.filter { it.bookId == bookId }.mapTo(HashSet()) { it.page }
    }
    var onlyFavorites by rememberSaveable(bookId) { mutableStateOf(false) }
    val shown = remember(onlyFavorites, starred, pageCount) {
        if (onlyFavorites) starred.filter { it in 0 until pageCount }.sorted() else (0 until pageCount).toList()
    }
    val thumbnails = remember(document) { MosaicThumbnails(document, pageAspectRatios) }
    LaunchedEffect(document, bookId) { store.completeImages(document, bookId) }

    Surface(modifier.fillMaxSize().testTag("PageMosaic"), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.comics_favorites_mosaic), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        Text(stringResource(R.string.comics_favorites_page_of, currentPage + 1, pageCount), maxLines = 1,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.comics_favorites_close)) }
                },
                actions = {
                    FilterChip(
                        selected = onlyFavorites,
                        onClick = { onlyFavorites = !onlyFavorites },
                        label = { Text(stringResource(R.string.comics_favorites_filter, starred.size)) },
                        leadingIcon = { FavoriteRibbon(onlyFavorites, animate = false, contentDescription = null, Modifier.size(18.dp)) },
                        modifier = Modifier.padding(end = 12.dp),
                    )
                },
                windowInsets = WindowInsets(0, 0, 0, 0),
            )
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.comics_favorites_mosaic_empty), textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                MosaicGrid(
                    pages = shown,
                    starred = starred,
                    currentPage = currentPage,
                    thumbnails = thumbnails,
                    colorFilter = colorFilter,
                    onSelectPage = onSelectPage,
                    onToggleFavorite = { store.toggle(document, bookId, it, book) },
                )
            }
        }
    }
}

@Composable
private fun MosaicGrid(
    pages: List<Int>,
    starred: Set<Int>,
    currentPage: Int,
    thumbnails: MosaicThumbnails,
    colorFilter: ColorFilter?,
    onSelectPage: (Int) -> Unit,
    onToggleFavorite: (Int) -> Unit,
) {
    val animate = rememberReaderMotionPolicy().animationsEnabled
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val available = maxWidth - 32.dp
        val columns = ((available + MOSAIC_GAP) / ((if (maxWidth < 600.dp) 100.dp else 136.dp) + MOSAIC_GAP)).toInt().coerceAtLeast(2)
        val cellWidth = (available - MOSAIC_GAP * (columns - 1)) / columns
        val pageHeight = cellWidth / MOSAIC_PAGE_RATIO
        val cellHeight = pageHeight + MOSAIC_LABEL_HEIGHT
        val density = LocalDensity.current
        val thumbnailWidth = with(density) { cellWidth.toPx() }.roundToInt().coerceIn(1, MAX_THUMBNAIL_WIDTH_PX)
        // Opens with the current page in the middle of the screen.
        val centring = with(density) { ((maxHeight - cellHeight) / 2).toPx() }.roundToInt().coerceAtLeast(0)
        val gridState = rememberLazyGridState(
            initialFirstVisibleItemIndex = pages.indexOf(currentPage).coerceAtLeast(0),
            initialFirstVisibleItemScrollOffset = -centring,
        )
        val doublePages = thumbnails.doublePages
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 8.dp,
                bottom = 16.dp + WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding(),
            ),
            horizontalArrangement = Arrangement.spacedBy(MOSAIC_GAP),
            verticalArrangement = Arrangement.spacedBy(MOSAIC_GAP),
        ) {
            items(
                items = pages,
                key = { it },
                span = { page -> GridItemSpan(if (page in doublePages) minOf(2, maxLineSpan) else 1) },
            ) { page ->
                MosaicPage(
                    page = page,
                    height = pageHeight,
                    thumbnails = thumbnails,
                    thumbnailWidth = thumbnailWidth,
                    isCurrent = page == currentPage,
                    isFavorite = page in starred,
                    animate = animate,
                    colorFilter = colorFilter,
                    isScrolling = { gridState.isScrollInProgress },
                    onSelect = { onSelectPage(page) },
                    onToggleFavorite = { onToggleFavorite(page) },
                )
            }
        }
    }
}

@Composable
private fun MosaicPage(
    page: Int,
    height: Dp,
    thumbnails: MosaicThumbnails,
    thumbnailWidth: Int,
    isCurrent: Boolean,
    isFavorite: Boolean,
    animate: Boolean,
    colorFilter: ColorFilter?,
    isScrolling: () -> Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    var thumbnail by remember(thumbnails, page) { mutableStateOf(thumbnails.cached(page)) }
    LaunchedEffect(thumbnails, page) {
        if (thumbnail == null) {
            // Pages flung past are gone before the delay ends, and are never decoded.
            if (isScrolling()) delay(120)
            thumbnail = thumbnails.load(page, thumbnailWidth)
        }
    }
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val pageLabel = stringResource(R.string.comics_favorites_page, page + 1)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().height(height).clip(shape)
                .background(colors.surfaceContainerHigh)
                .border(if (isCurrent) 3.dp else 1.dp, if (isCurrent) colors.primary else colors.outlineVariant, shape)
                .clickable(role = Role.Button, onClick = onSelect)
                .semantics {
                    contentDescription = pageLabel
                    selected = isCurrent
                },
        ) {
            thumbnail?.let { bitmap ->
                val image = remember(bitmap) { bitmap.asImageBitmap() }
                Image(image, contentDescription = null, Modifier.fillMaxSize().padding(if (isCurrent) 3.dp else 1.dp),
                    contentScale = ContentScale.Fit, colorFilter = colorFilter)
            }
            IconToggleButton(
                checked = isFavorite,
                onCheckedChange = { onToggleFavorite() },
                modifier = Modifier.align(Alignment.TopEnd).size(48.dp),
            ) {
                Box(
                    Modifier.size(30.dp).background(Color.Black.copy(alpha = if (isFavorite) 0.7f else 0.45f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    FavoriteRibbon(
                        isFavorite = isFavorite,
                        animate = animate,
                        contentDescription = stringResource(
                            if (isFavorite) R.string.comics_favorites_remove_page else R.string.comics_favorites_add_page, page + 1,
                        ),
                        modifier = Modifier.size(20.dp),
                        tint = Color.White,
                    )
                }
            }
        }
        Box(Modifier.height(MOSAIC_LABEL_HEIGHT), contentAlignment = Alignment.Center) {
            Text(
                "${page + 1}",
                Modifier.background(if (isCurrent) colors.primary else Color.Transparent, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 2.dp),
                color = if (isCurrent) colors.onPrimary else colors.onSurfaceVariant,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** The thumbnails of one album: the last ones in memory, two decoded at a time. */
@Stable
private class MosaicThumbnails(private val document: ReaderDocument, pageAspectRatios: List<Float>) {
    private val renders = Semaphore(2)
    private val cache = object : LruCache<Int, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(48L * 1024 * 1024).toInt(),
    ) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.allocationByteCount
    }

    /** Pages taking two columns. */
    var doublePages: Set<Int> by mutableStateOf<Set<Int>>(
        // The reader first gives every page the ratio of the cover, which tells nothing.
        if (pageAspectRatios.distinct().size < 2) emptySet()
        else pageAspectRatios.indices.filterTo(HashSet()) { pageAspectRatios[it] >= DOUBLE_PAGE_RATIO },
    )
        private set

    fun cached(page: Int): Bitmap? = cache.get(page)

    /** To be called on the main thread; null when the page cannot be read. */
    suspend fun load(page: Int, widthPx: Int): Bitmap? {
        val bitmap = renders.withPermit {
            withContext(Dispatchers.IO) {
                cache.get(page) ?: renderPageImage(document, page, widthPx)?.also { cache.put(page, it) }
            }
        } ?: return null
        val isDouble = bitmap.width >= bitmap.height * DOUBLE_PAGE_RATIO
        if (isDouble != (page in doublePages)) doublePages = if (isDouble) doublePages + page else doublePages - page
        return bitmap
    }
}
