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
package com.aryan.reader.comics.margin

import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.min
import com.aryan.reader.comics.panels.height
import com.aryan.reader.comics.panels.width
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aryan.reader.R
import com.aryan.reader.comics.favorites.FavoriteRibbon
import com.aryan.reader.comics.favorites.rememberFavoritePagesStore
import com.aryan.reader.comics.journal.ReadingJournalStore
import com.aryan.reader.comics.panels.PanelRect
import com.aryan.reader.dashboardCaption
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.pdf.ReaderDocument
import com.aryan.reader.shared.ui.InkIcons
import com.aryan.reader.shared.ui.ink.InkFrameWidth
import com.aryan.reader.shared.ui.ink.inkColor
import com.aryan.reader.shared.ui.rememberReaderMotionPolicy
import kotlin.math.roundToInt

/*
 * « Un toucher »: at rest the reader shows nothing but the page. One touch, and the page steps
 * back; the commands are written in the margin it leaves, never on the drawing.
 */

/** The page's step back: 0 while it is read, 1 once the margin is there. */
@Stable
internal class ComicMarginStep(val geometry: ComicMarginGeometry, val active: Boolean, val progress: State<Float>)

@Composable
internal fun rememberComicMarginStep(space: ComicMarginSpace, active: Boolean): ComicMarginStep {
    val animate = rememberReaderMotionPolicy().animationsEnabled
    val progress = animateFloatAsState(if (active) 1f else 0f, if (animate) tween(STEP_MS) else snap(), label = "ComicMargin")
    val geometry = remember(space) { comicMarginGeometry(space) }
    return remember(geometry, active, progress) { ComicMarginStep(geometry, active, progress) }
}

/** Draws the pages a step back, cut to the page so that nothing but it stands on the paper. */
internal fun Modifier.comicMarginStep(step: ComicMarginStep?): Modifier = if (step == null) this else graphicsLayer {
    val progress = step.progress.value
    if (progress <= 0f) return@graphicsLayer
    val geometry = step.geometry
    transformOrigin = TransformOrigin(0f, 0f)
    scaleX = lerp(1f, geometry.scale, progress)
    scaleY = scaleX
    translationX = geometry.offsetX.dp.toPx() * progress
    translationY = geometry.offsetY.dp.toPx() * progress
    shape = PageShape(geometry.source, progress)
    clip = true
}

private data class PageShape(val page: MarginRect, val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        Outline.Rounded(
            RoundRect(
                lerp(0f, page.left.dp.toPx(), progress), lerp(0f, page.top.dp.toPx(), progress),
                lerp(size.width, page.right.dp.toPx(), progress), lerp(size.height, page.bottom.dp.toPx(), progress),
                CornerRadius(PAGE_CORNER.toPx() * progress),
            )
        )
    }
}

/** The paper the page steps back on; a touch on it brings the page forward again. */
@Composable
internal fun BoxScope.ComicMarginPaper(step: ComicMarginStep, onClose: () -> Unit) {
    val paper = MaterialTheme.colorScheme.background
    Box(
        Modifier.matchParentSize()
            .graphicsLayer { alpha = step.progress.value }
            .background(paper)
            .then(
                if (step.active) Modifier.clearAndSetSemantics {}.clickable(remember { MutableInteractionSource() }, null, onClick = onClose)
                else Modifier
            )
    )
}

/** The album's title, then its series and volume. */
internal fun comicHeading(book: RecentFileItem): Pair<String, String> {
    val caption = dashboardCaption(book)
    val tome = caption.subtitle.substringBefore(" · ")
    val album = caption.subtitle.substringAfter(" · ", "")
    if (album.isBlank()) return caption.title to caption.subtitle
    val number = tome.removePrefix("T").takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: tome
    return album to "${caption.title} $number"
}

/** What the margin shows; page numbers are those of the file, 0-based. */
@Stable
internal class ComicMarginContent(
    val book: RecentFileItem?,
    val document: ReaderDocument?,
    val bookId: String?,
    val page: Int,
    val pageCount: Int,
    val rightToLeft: Boolean,
    val hasTop: Boolean,
    val hasBottom: Boolean,
    val statusBar: Float,
    val isImageAdjusted: Boolean,
    /** The page left by the last jump, if any. */
    val jumpBackPage: Int?,
    /** How many of the reader's own buttons (next album...) stand at the end of the page number's line. */
    val albumButtons: Int,
)

@Composable
internal fun BoxScope.ComicMargin(
    step: ComicMarginStep,
    content: ComicMarginContent,
    layouts: Map<Int, List<PanelRect>>,
    onBack: () -> Unit,
    onPanels: () -> Unit,
    onImage: () -> Unit,
    onTools: () -> Unit,
    onGoToPage: (Int) -> Unit,
    onJumpBack: () -> Unit,
    tabs: @Composable () -> Unit,
) {
    val visible by remember(step) { androidx.compose.runtime.derivedStateOf { step.progress.value > 0f } }
    if (!visible) return
    val geometry = step.geometry
    Box(Modifier.matchParentSize().graphicsLayer { alpha = step.progress.value }) {
        if (content.hasTop) {
            Column(Modifier.fillMaxWidth().padding(top = content.statusBar.dp)) {
                MarginTitle(content.book, geometry.side, onBack)
                tabs()
            }
        }
        Column(
            Modifier.align(Alignment.TopEnd).offset(y = geometry.target.top.dp)
                .width(geometry.tools.dp).height(geometry.target.height.dp).wrapContentHeight().heightIn(max = TOOLS_HEIGHT).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            val labels = geometry.target.height >= LABELLED_TOOLS_HEIGHT
            MarginTool(InkIcons.Panels, stringResource(R.string.comics_margin_panels), labels, "PanelReaderButton", onClick = onPanels)
            MarginTool(InkIcons.Image, stringResource(R.string.comics_margin_image), labels, "ComicImageButton", content.isImageAdjusted, onImage)
            KeepTool(content, labels)
            MarginTool(InkIcons.Tools, stringResource(R.string.comics_margin_tools), labels, "ComicMarginTools", onClick = onTools)
        }
        if (content.hasBottom) MarginRail(geometry, content, layouts, onGoToPage, onJumpBack)
    }
}

private const val STEP_MS = 240
private const val LABELLED_TOOLS_HEIGHT = 300f
private val TOOLS_HEIGHT = 440.dp

@Composable
private fun MarginTitle(book: RecentFileItem?, side: Float, onBack: () -> Unit) {
    val (title, series) = remember(book) { book?.let(::comicHeading) ?: ("" to "") }
    Row(
        Modifier.fillMaxWidth().height(MARGIN_TITLE_HEIGHT.dp).padding(start = (side - 10f).coerceAtLeast(4f).dp, end = side.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("ComicMarginBack")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back), Modifier.size(28.dp), tint = inkColor)
        }
        Text(title, Modifier.weight(1f, fill = false), color = MaterialTheme.colorScheme.onBackground, maxLines = 1,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
        if (series.isNotBlank()) {
            Text(series, Modifier.weight(0.7f, fill = false).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun MarginTool(
    icon: ImageVector,
    label: String,
    labelled: Boolean,
    tag: String,
    active: Boolean = false,
    onClick: () -> Unit,
) = MarginToolFrame(label, labelled, tag, true, onClick) { modifier ->
    // A tool at work is boxed like a caption.
    Icon(icon, if (labelled) null else label, if (active) modifier.background(MaterialTheme.colorScheme.primaryContainer) else modifier,
        tint = if (active) MaterialTheme.colorScheme.onPrimaryContainer else inkColor)
}

@Composable
private fun MarginToolFrame(
    label: String,
    labelled: Boolean,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
    icon: @Composable (Modifier) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick).testTag(tag)
            .padding(vertical = if (labelled) 8.dp else 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        icon(Modifier.size(40.dp))
        if (labelled) {
            Text(label, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center, maxLines = 1,
                style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun KeepTool(content: ComicMarginContent, labelled: Boolean) {
    val store = rememberFavoritePagesStore()
    val pages by store.pages.collectAsStateWithLifecycle()
    val bookId = content.bookId
    val kept = remember(pages, bookId, content.page) { pages.any { it.page == content.page && it.bookId == bookId } }
    val label = stringResource(if (kept) R.string.comics_margin_kept else R.string.comics_margin_keep)
    // Another page's ribbon is another ribbon: turning a page must not play the animation.
    androidx.compose.runtime.key(bookId, content.page) {
        MarginToolFrame(label, labelled, "FavoritePageButton", content.document != null && bookId != null, onClick = {
            if (content.document != null && bookId != null) store.toggle(content.document, bookId, content.page, content.book)
        }) { modifier ->
            FavoriteRibbon(
                isFavorite = kept,
                animate = rememberReaderMotionPolicy().animationsEnabled,
                contentDescription = if (labelled) null else label,
                modifier = modifier,
                tint = if (kept) MaterialTheme.colorScheme.primary else inkColor,
            )
        }
    }
}

@Composable
private fun BoxScope.MarginRail(
    geometry: ComicMarginGeometry,
    content: ComicMarginContent,
    layouts: Map<Int, List<PanelRect>>,
    onGoToPage: (Int) -> Unit,
    onJumpBack: () -> Unit,
) {
    val context = LocalContext.current
    val sessions by remember(context) { ReadingJournalStore.get(context) }.sessions.collectAsStateWithLifecycle()
    val pace = remember(sessions, content.bookId) { readingPaceMs(sessions, content.bookId) }
    // The page under the finger, until it is lifted.
    var sought by remember(content.bookId) { mutableStateOf<Int?>(null) }
    val page = sought ?: content.page
    Column(
        Modifier.align(Alignment.BottomStart).fillMaxWidth()
            .padding(start = geometry.side.dp, end = geometry.side.dp, bottom = (geometry.bottom - MARGIN_LABEL_HEIGHT - geometry.rail.height).dp),
    ) {
        Row(Modifier.fillMaxWidth().height(MARGIN_LABEL_HEIGHT.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.comics_margin_page, page + 1), Modifier.testTag("PageNumberIndicator"), maxLines = 1,
                color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleLarge)
            val back = content.jumpBackPage?.takeIf { sought == null }
            if (back != null) {
                com.aryan.reader.shared.ui.whitebear.TextButton(
                    onClick = onJumpBack,
                    modifier = Modifier.padding(start = 12.dp).testTag("ComicMarginJumpBack"),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                    val label = stringResource(R.string.comics_margin_back_to, back + 1)
                    Icon(Icons.AutoMirrored.Filled.Undo, label, Modifier.size(18.dp))
                    Text("${back + 1}", Modifier.padding(start = 6.dp).clearAndSetSemantics {})
                }
            }
            // One button leaves room for the time left; more of them only stand near the end.
            if (content.albumButtons <= 1) {
                Text(remainingText(content.pageCount - 1 - page, pace),
                    Modifier.weight(1f).padding(start = 12.dp, end = if (content.albumButtons == 1) ALBUM_BUTTON_WIDTH else 0.dp),
                    color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge)
            }
        }
        RailCanvas(geometry.rail, page, layouts, content, { sought = it }, onGoToPage)
    }
}

@Composable
private fun RailCanvas(
    rail: PageRail,
    page: Int,
    layouts: Map<Int, List<PanelRect>>,
    content: ComicMarginContent,
    onSeek: (Int?) -> Unit,
    onGoToPage: (Int) -> Unit,
) {
    val read = inkColor
    val toCome = MaterialTheme.colorScheme.outlineVariant
    val highlight = MaterialTheme.colorScheme.primaryContainer
    val onHighlight = MaterialTheme.colorScheme.onPrimaryContainer
    val rightToLeft = content.rightToLeft
    val seek by rememberUpdatedState(onSeek)
    val go by rememberUpdatedState(onGoToPage)
    val description = stringResource(R.string.comics_margin_rail)
    val position = stringResource(R.string.comics_panel_page_of, page + 1, content.pageCount)
    Canvas(
        Modifier.fillMaxWidth().height(rail.height.dp).testTag("ComicPageRail")
            .clearAndSetSemantics {
                contentDescription = description
                stateDescription = position
                progressBarRangeInfo = ProgressBarRangeInfo(page.toFloat(), 0f..(content.pageCount - 1).coerceAtLeast(1).toFloat())
                setProgress { go(it.roundToInt()); true }
            }
            .pointerInput(rail, rightToLeft) {
                awaitEachGesture {
                    fun pageAt(position: Offset) = rail.pageAt(position.x.toDp().value, position.y.toDp().value, rightToLeft)
                    val down = awaitFirstDown()
                    down.consume()
                    var target = pageAt(down.position)
                    seek(target)
                    // Lifted away from the rail, the finger changes nothing.
                    var cancelled = false
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        if (change == null) { cancelled = true; break }
                        change.consume()
                        cancelled = change.position.y < -CANCEL_DISTANCE.toPx()
                        target = pageAt(change.position)
                        seek(if (cancelled) null else target)
                        if (!change.pressed) break
                    }
                    if (!cancelled) go(target)
                    seek(null)
                }
            }
    ) {
        val current = rail.cellOf(page)
        val outline = Path()
        for (cell in 0 until rail.cellCount) {
            val rect = rail.cellRect(cell, rightToLeft)
            val area = Rect(rect.left.dp.toPx(), rect.top.dp.toPx(), rect.right.dp.toPx(), rect.bottom.dp.toPx())
            if (cell == current) {
                val frame = InkFrameWidth.toPx()
                val around = area.inflate(frame * 1.5f)
                val corner = CornerRadius(CELL_CORNER.toPx() + frame * 1.5f)
                drawRoundRect(highlight, around.topLeft, around.size, corner)
                drawRoundRect(read, around.topLeft, around.size, corner, style = Stroke(frame))
            }
            val panels = if (rail.pagesPerCell == 1 && rail.cellWidth >= MIN_PANEL_CELL) layouts[cell] else null
            outline.rewind()
            outline.addRoundRect(RoundRect(area, CornerRadius(min(CELL_CORNER.toPx(), area.width / 3))))
            clipPath(outline) {
                drawMiniature(area, panels, if (cell == current) onHighlight else if (cell < current) read else toCome)
            }
        }
    }
}

private val PAGE_CORNER = 10.dp
private val CELL_CORNER = 3.dp
private val CANCEL_DISTANCE = 96.dp
private val ALBUM_BUTTON_WIDTH = 160.dp
private const val MIN_PANEL_CELL = 10f

/** A page seen from far away: its panels as flat blocks, or one block where there are none. */
private fun DrawScope.drawMiniature(area: Rect, panels: List<PanelRect>?, color: Color) {
    if (panels == null || panels.size < 2) {
        drawRect(color, area.topLeft, area.size)
        return
    }
    val bounds = panelBounds(panels)
    val gutter = 0.75.dp.toPx()
    panels.forEach { panel ->
        val left = area.left + (panel.left - bounds.left) / bounds.width * area.width
        val right = area.left + (panel.right - bounds.left) / bounds.width * area.width
        val top = area.top + (panel.top - bounds.top) / bounds.height * area.height
        val bottom = area.top + (panel.bottom - bounds.top) / bounds.height * area.height
        val from = Offset(if (left > area.left + 0.5f) left + gutter else left, if (top > area.top + 0.5f) top + gutter else top)
        val to = Offset(if (right < area.right - 0.5f) right - gutter else right, if (bottom < area.bottom - 0.5f) bottom - gutter else bottom)
        if (to.x > from.x && to.y > from.y) drawRect(color, from, Size(to.x - from.x, to.y - from.y))
    }
}

/** The page without its margins, which would only make the miniature smaller. */
private fun panelBounds(panels: List<PanelRect>) = PanelRect(
    panels.minOf { it.left }, panels.minOf { it.top }, panels.maxOf { it.right }, panels.maxOf { it.bottom },
)
