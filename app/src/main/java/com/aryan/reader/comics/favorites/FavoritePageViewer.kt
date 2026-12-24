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

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.aryan.reader.R
import com.aryan.reader.shared.ui.rememberReaderMotionPolicy
import com.aryan.reader.shared.ui.whitebear.AlertDialog
import com.aryan.reader.shared.ui.whitebear.OutlinedButton
import com.aryan.reader.shared.ui.whitebear.TextButton
import kotlinx.coroutines.launch

private const val MAX_ZOOM = 5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private val SCRIM = Color.Black.copy(alpha = 0.6f)

/** The favourite [pages] full screen, one per swipe; a tap hides or shows the controls. */
@Composable
internal fun FavoritePageViewer(
    store: FavoritePagesStore,
    pages: List<FavoritePage>,
    initialId: String,
    isOwned: (FavoritePage) -> Boolean,
    onOpen: (FavoritePage) -> Unit,
    onShare: (FavoritePage) -> Unit,
    onRemove: (FavoritePage) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val pagerState = rememberPagerState(initialPage = pages.indexOfFirst { it.id == initialId }.coerceAtLeast(0)) { pages.size }
    var showControls by rememberSaveable { mutableStateOf(true) }
    val animate = rememberReaderMotionPolicy().animationsEnabled
    val current = pages.getOrNull(pagerState.currentPage) ?: pages.lastOrNull()
    var annotated by remember { mutableStateOf<FavoritePage?>(null) }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("FavoritePageViewer")) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                key = { pages.getOrNull(it)?.id ?: it },
            ) { index ->
                pages.getOrNull(index)?.let { page ->
                    ZoomablePage(store, page, isCurrent = pagerState.currentPage == index, animate = animate) {
                        showControls = !showControls
                    }
                }
            }
            if (current != null) {
                val enter = if (animate) fadeIn() else EnterTransition.None
                val exit = if (animate) fadeOut() else ExitTransition.None
                AnimatedVisibility(showControls, Modifier.align(Alignment.TopCenter), enter, exit) {
                    ViewerTitle(current, onDismiss)
                }
                AnimatedVisibility(showControls, Modifier.align(Alignment.BottomCenter), enter, exit) {
                    ViewerActions(
                        owned = isOwned(current),
                        onOpen = { onOpen(current) },
                        onNote = { annotated = current },
                        onShare = { onShare(current) },
                        onRemove = { onRemove(current) },
                    )
                }
            }
        }
    }
    annotated?.let { page ->
        NoteDialog(page.note.orEmpty(), onDismiss = { annotated = null }) {
            store.setNote(page, it)
            annotated = null
        }
    }
}

@Composable
private fun ViewerTitle(page: FavoritePage, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(SCRIM)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(end = 16.dp, top = 4.dp, bottom = 8.dp),
    ) {
        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.comics_favorites_close)) }
        Column(Modifier.weight(1f).padding(top = 4.dp)) {
            val pageLabel = stringResource(R.string.comics_favorites_page, page.page + 1)
            Text(page.title.ifBlank { pageLabel }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Text(listOf(page.subtitle, pageLabel).filter(String::isNotBlank).joinToString(" · "), maxLines = 1,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.8f))
            page.note?.let {
                Text(it, Modifier.padding(top = 4.dp), maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ViewerActions(
    owned: Boolean,
    onOpen: () -> Unit,
    onNote: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(SCRIM)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.weight(1f)) {
            if (owned) {
                OutlinedButton(onClick = onOpen, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.comics_favorites_open), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Text(stringResource(R.string.comics_favorites_album_gone), style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.8f))
            }
        }
        IconButton(onClick = onNote) { Icon(Icons.Default.Edit, stringResource(R.string.comics_favorites_note)) }
        IconButton(onClick = onShare) { Icon(Icons.Default.Share, stringResource(R.string.comics_favorites_share)) }
        IconButton(onClick = onRemove) { Icon(Icons.Default.Delete, stringResource(R.string.comics_favorites_remove)) }
    }
}

@Composable
private fun NoteDialog(note: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(note) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.comics_favorites_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.comics_favorites_cancel)) } },
        title = { Text(stringResource(R.string.comics_favorites_note)) },
        text = {
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), maxLines = 5,
                placeholder = { Text(stringResource(R.string.comics_favorites_note_hint)) })
        },
    )
}

@Composable
private fun ZoomablePage(store: FavoritePagesStore, page: FavoritePage, isCurrent: Boolean, animate: Boolean, onTap: () -> Unit) {
    val zoom = remember { PageZoom() }
    val scope = rememberCoroutineScope()
    val currentOnTap by rememberUpdatedState(onTap)
    val currentAnimate by rememberUpdatedState(animate)
    LaunchedEffect(isCurrent) { if (!isCurrent) zoom.reset() }
    Box(
        Modifier.fillMaxSize().clipToBounds()
            .onSizeChanged { zoom.resize(it) }
            .pointerInput(zoom) {
                detectTapGestures(
                    onDoubleTap = { position ->
                        scope.launch { zoom.toggle(position, currentAnimate) }
                    },
                    onTap = { currentOnTap() },
                )
            }
            .pointerInput(zoom) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var dragged = Offset.Zero
                    var moving = false
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        // One finger on an unzoomed page belongs to the pager.
                        if (fingers > 1 || (fingers == 1 && zoom.isZoomed)) {
                            val pan = event.calculatePan()
                            val scaling = event.calculateZoom()
                            dragged += pan
                            // Below the touch slop it may still be a tap.
                            if (fingers > 1 || dragged.getDistance() > viewConfiguration.touchSlop) moving = true
                            if (moving && (pan != Offset.Zero || scaling != 1f)) {
                                zoom.transform(event.calculateCentroid(useCurrent = false), pan, scaling)
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        FavoritePageImage(
            store, page,
            contentDescription = stringResource(R.string.comics_favorites_page, page.page + 1),
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            },
        )
    }
}

/** Zoom of a page filling [resize]'s area, scaled around its centre. */
@Stable
private class PageZoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set
    private var size = IntSize.Zero

    val isZoomed: Boolean get() = scale > 1.01f

    fun resize(newSize: IntSize) {
        size = newSize
        offset = clamped(offset, scale)
    }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    fun transform(centroid: Offset, pan: Offset, zoom: Float) {
        val newScale = (scale * zoom).coerceIn(1f, MAX_ZOOM)
        val focus = centroid - centre()
        // What is under the fingers stays under them.
        offset = clamped(focus - (focus - offset) * (newScale / scale) + pan, newScale)
        scale = newScale
    }

    suspend fun toggle(position: Offset, animated: Boolean) {
        val fromScale = scale
        val fromOffset = offset
        val toScale = if (isZoomed) 1f else DOUBLE_TAP_ZOOM
        val focus = position - centre()
        val toOffset = if (toScale == 1f) Offset.Zero else clamped(focus - (focus - fromOffset) * (toScale / fromScale), toScale)
        if (animated) {
            animate(0f, 1f) { progress, _ ->
                scale = fromScale + (toScale - fromScale) * progress
                offset = fromOffset + (toOffset - fromOffset) * progress
            }
        }
        scale = toScale
        offset = toOffset
    }

    private fun centre() = Offset(size.width / 2f, size.height / 2f)

    private fun clamped(value: Offset, scale: Float): Offset {
        val maxX = size.width * (scale - 1f) / 2f
        val maxY = size.height * (scale - 1f) / 2f
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }
}
