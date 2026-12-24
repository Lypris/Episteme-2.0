package com.aryan.reader.comics.panels

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

internal val FULL_PAGE = PanelRect(0f, 0f, 1f, 1f)

internal val PanelRect.width: Float get() = right - left
internal val PanelRect.height: Float get() = bottom - top
internal fun PanelRect.contains(x: Float, y: Float): Boolean = x in left..right && y in top..bottom

internal enum class PanelStepKind { WHOLE_PAGE, PAGE_PART, PANEL, PANEL_PART }

/**
 * One stop of the guided reading: [frame] is what the camera shows, [lit] what stays bright. They differ for a panel
 * read in two halves, which stays bright as a whole. [part] numbers the stops of a split page or panel.
 */
internal data class PanelStep(
    val kind: PanelStepKind,
    val frame: PanelRect,
    val lit: PanelRect,
    val panelIndex: Int = -1,
    val part: Int = 0,
)

/** The screen, in pixels; the insets are the parts hidden by a camera cutout. */
internal data class PanelViewport(
    val width: Float,
    val height: Float,
    val density: Float = 1f,
    val insetLeft: Float = 0f,
    val insetTop: Float = 0f,
    val insetRight: Float = 0f,
    val insetBottom: Float = 0f,
) {
    val contentWidth: Float get() = width - insetLeft - insetRight
    val contentHeight: Float get() = height - insetTop - insetBottom
    val centerX: Float get() = insetLeft + contentWidth / 2f
    val centerY: Float get() = insetTop + contentHeight / 2f
    val isUsable: Boolean get() = contentWidth > 1f && contentHeight > 1f

    companion object {
        val None = PanelViewport(0f, 0f)
    }
}

// Below this width given to a page (in dp), lettering gets hard to read: see [tooSmall].
private const val COMFORTABLE_PAGE_WIDTH_DP = 680f

// A split must enlarge the picture at least this much to be worth the extra step.
private const val MIN_SPLIT_GAIN = 1.6f
private const val SPLIT_PART = 0.56f

// A page this much taller than the screen, once as wide as the screen, is read going down.
private const val TALL_PAGE_RATIO = 1.35f
private const val PAGE_PART_OVERLAP = 0.12f
private const val MAX_PAGE_PARTS = 60
private const val DOUBLE_PAGE_ASPECT = 1.1f

/** The stops of a page. [pageWidth] and [pageHeight] only matter by their ratio. Never empty. */
internal fun buildPanelSteps(
    panels: List<PanelRect>,
    pageWidth: Float,
    pageHeight: Float,
    viewport: PanelViewport,
    wholePageFirst: Boolean,
    rightToLeft: Boolean,
): List<PanelStep> {
    val whole = PanelStep(PanelStepKind.WHOLE_PAGE, FULL_PAGE, FULL_PAGE)
    if (!viewport.isUsable || pageWidth <= 0f || pageHeight <= 0f) return listOf(whole)
    val metrics = PageMetrics(pageWidth, pageHeight, viewport)

    if (panels.size < 2) {
        val frames = metrics.pageParts() ?: metrics.halves(FULL_PAGE, rightToLeft).takeIf { metrics.isDoublePage }
        if (frames == null) return listOf(whole)
        val parts = frames.mapIndexed { index, frame ->
            PanelStep(PanelStepKind.PAGE_PART, frame, FULL_PAGE, part = index)
        }
        return if (wholePageFirst) listOf(whole) + parts else parts
    }

    return buildList {
        if (wholePageFirst) add(whole)
        panels.forEachIndexed { index, panel ->
            val halves = metrics.halves(panel, rightToLeft)
            if (halves == null) {
                add(PanelStep(PanelStepKind.PANEL, panel, panel, index))
            } else {
                halves.forEachIndexed { part, half ->
                    add(PanelStep(PanelStepKind.PANEL_PART, half, panel, index, part))
                }
            }
        }
    }
}

private class PageMetrics(val pageWidth: Float, val pageHeight: Float, val viewport: PanelViewport) {
    val isDoublePage = pageWidth / pageHeight > DOUBLE_PAGE_ASPECT

    /** Frames as wide as the page and as high as the screen, from top to bottom; null when the page need not be cut. */
    fun pageParts(): List<PanelRect>? {
        val shownHeight = pageHeight * viewport.contentWidth / pageWidth
        val screens = shownHeight / viewport.contentHeight
        if (screens <= TALL_PAGE_RATIO) return null
        val count = ceil((screens - PAGE_PART_OVERLAP) / (1f - PAGE_PART_OVERLAP) - 0.01f).toInt().coerceIn(2, MAX_PAGE_PARTS)
        val height = 1f / screens
        return List(count) { index ->
            val top = (1f - height) * index / (count - 1)
            PanelRect(0f, top, 1f, top + height)
        }
    }

    /** The two halves of a rect that would be shown too small in one piece, in reading order; null otherwise. */
    fun halves(rect: PanelRect, rightToLeft: Boolean): List<PanelRect>? {
        val width = rect.width * pageWidth
        val height = rect.height * pageHeight
        if (width <= 0f || height <= 0f) return null
        val byWidth = viewport.contentWidth / width
        val byHeight = viewport.contentHeight / height
        val scale = min(byWidth, byHeight)
        if (!tooSmall(scale)) return null
        val sideways = byWidth < byHeight
        val splitScale = if (sideways) min(byWidth / SPLIT_PART, byHeight) else min(byWidth, byHeight / SPLIT_PART)
        if (splitScale < scale * MIN_SPLIT_GAIN) return null
        return if (sideways) {
            val left = rect.copy(right = rect.left + rect.width * SPLIT_PART)
            val right = rect.copy(left = rect.right - rect.width * SPLIT_PART)
            if (rightToLeft) listOf(right, left) else listOf(left, right)
        } else {
            listOf(
                rect.copy(bottom = rect.top + rect.height * SPLIT_PART),
                rect.copy(top = rect.bottom - rect.height * SPLIT_PART),
            )
        }
    }

    private fun tooSmall(scale: Float): Boolean {
        val singlePageWidth = if (isDoublePage) pageWidth / 2f else pageWidth
        return singlePageWidth * scale / max(viewport.density, 0.1f) < COMFORTABLE_PAGE_WIDTH_DP
    }
}

/** The stop of [steps] that shows the same thing as [old], after a rotation or a change of the options. */
internal fun matchPanelStep(old: PanelStep?, steps: List<PanelStep>): Int {
    if (old == null || steps.isEmpty()) return 0
    val same = steps.indexOfFirst { it.kind == old.kind && it.lit == old.lit && it.part == old.part }
    if (same >= 0) return same
    if (old.panelIndex < 0) return 0
    return steps.indexOfFirst { it.lit == old.lit }.coerceAtLeast(0)
}

internal sealed interface PanelMove {
    data class Step(val index: Int) : PanelMove

    /** Another page, entered by its last stop when going back. */
    data class Page(val page: Int, val atEnd: Boolean) : PanelMove
    data object Finished : PanelMove
    data object None : PanelMove
}

internal fun nextPanelMove(page: Int, step: Int, stepCount: Int, pageCount: Int): PanelMove = when {
    step + 1 < stepCount -> PanelMove.Step(step + 1)
    page + 1 < pageCount -> PanelMove.Page(page + 1, atEnd = false)
    else -> PanelMove.Finished
}

internal fun previousPanelMove(page: Int, step: Int): PanelMove = when {
    step > 0 -> PanelMove.Step(step - 1)
    page > 0 -> PanelMove.Page(page - 1, atEnd = true)
    else -> PanelMove.None
}

internal enum class PanelTapZone { PREVIOUS, CONTROLS, NEXT }

/** The right part of the screen goes on, the left one goes back; both change sides in a manga. */
internal fun panelTapZone(x: Float, width: Float, rightToLeft: Boolean): PanelTapZone {
    if (width <= 0f) return PanelTapZone.CONTROLS
    val along = (x / width).let { if (rightToLeft) 1f - it else it }
    return when {
        along < 0.25f -> PanelTapZone.PREVIOUS
        along > 0.60f -> PanelTapZone.NEXT
        else -> PanelTapZone.CONTROLS
    }
}

/** Share of the album already read, 0..1, the current stop included. */
internal fun panelAlbumProgress(page: Int, step: Int, stepCount: Int, pageCount: Int): Float {
    if (pageCount <= 0) return 0f
    val withinPage = if (stepCount > 0) (step + 1f) / stepCount else 0f
    return ((page + withinPage) / pageCount).coerceIn(0f, 1f)
}
