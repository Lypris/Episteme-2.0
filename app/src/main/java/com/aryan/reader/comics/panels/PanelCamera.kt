package com.aryan.reader.comics.panels

import kotlin.math.max
import kotlin.math.min

/**
 * What the screen shows of a page: the page point at the centre of the screen and the screen pixels per page unit.
 * Page units are the pixels of the page bitmap.
 */
internal data class PanelView(val centerX: Float, val centerY: Float, val scale: Float) {
    fun toScreenX(x: Float, viewport: PanelViewport): Float = viewport.centerX + (x - centerX) * scale
    fun toScreenY(y: Float, viewport: PanelViewport): Float = viewport.centerY + (y - centerY) * scale
    fun toPageX(x: Float, viewport: PanelViewport): Float = centerX + (x - viewport.centerX) / scale
    fun toPageY(y: Float, viewport: PanelViewport): Float = centerY + (y - viewport.centerY) / scale
}

/** The camera, the lit part of the page and how much the rest is dimmed (0..1 of the chosen strength). */
internal data class PanelPose(val view: PanelView, val lit: PanelRect, val dim: Float)

private const val MAX_PANEL_ZOOM = 5f
private const val MAX_USER_ZOOM = 5f
private const val MIN_USER_ZOOM = 0.6f

/** Fits [rect] in the screen, [margin] pixels away from its edges and centred. */
internal fun fitPanelView(
    rect: PanelRect,
    pageWidth: Float,
    pageHeight: Float,
    viewport: PanelViewport,
    margin: Float,
): PanelView {
    val pageFit = min(viewport.contentWidth / pageWidth, viewport.contentHeight / pageHeight)
    val width = max(rect.width * pageWidth, 1f)
    val height = max(rect.height * pageHeight, 1f)
    val scale = min(
        max(viewport.contentWidth - 2 * margin, 1f) / width,
        max(viewport.contentHeight - 2 * margin, 1f) / height,
    )
    return PanelView(
        centerX = (rect.left + rect.right) / 2f * pageWidth,
        centerY = (rect.top + rect.bottom) / 2f * pageHeight,
        scale = min(scale, pageFit * MAX_PANEL_ZOOM),
    )
}

internal fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t

/** Moves the edges of the visible area in straight lines, so that a travel never swings past its target. */
internal fun lerp(from: PanelView, to: PanelView, t: Float): PanelView = PanelView(
    centerX = lerp(from.centerX, to.centerX, t),
    centerY = lerp(from.centerY, to.centerY, t),
    scale = 1f / lerp(1f / from.scale, 1f / to.scale, t),
)

internal fun lerp(from: PanelRect, to: PanelRect, t: Float): PanelRect = PanelRect(
    lerp(from.left, to.left, t),
    lerp(from.top, to.top, t),
    lerp(from.right, to.right, t),
    lerp(from.bottom, to.bottom, t),
)

internal fun lerp(from: PanelPose, to: PanelPose, t: Float): PanelPose =
    PanelPose(lerp(from.view, to.view, t), lerp(from.lit, to.lit, t), lerp(from.dim, to.dim, t))

/** A pinch or a pan: the page point under the fingers follows them. [rest] is the view of the current stop. */
internal fun transformPanelView(
    view: PanelView,
    rest: PanelView,
    pageWidth: Float,
    pageHeight: Float,
    viewport: PanelViewport,
    centroidX: Float,
    centroidY: Float,
    panX: Float,
    panY: Float,
    zoom: Float,
): PanelView {
    val scale = (view.scale * zoom).coerceIn(rest.scale * MIN_USER_ZOOM, rest.scale * MAX_USER_ZOOM)
    val pageX = view.toPageX(centroidX, viewport)
    val pageY = view.toPageY(centroidY, viewport)
    return PanelView(
        centerX = (pageX - (centroidX + panX - viewport.centerX) / scale).coerceIn(0f, pageWidth),
        centerY = (pageY - (centroidY + panY - viewport.centerY) / scale).coerceIn(0f, pageHeight),
        scale = scale,
    )
}

/** The part of the page on screen, in page units; null when none is. */
internal fun visiblePageArea(
    view: PanelView,
    pageWidth: Float,
    pageHeight: Float,
    viewport: PanelViewport,
): PanelRect? {
    val area = PanelRect(
        view.toPageX(0f, viewport).coerceIn(0f, pageWidth),
        view.toPageY(0f, viewport).coerceIn(0f, pageHeight),
        view.toPageX(viewport.width, viewport).coerceIn(0f, pageWidth),
        view.toPageY(viewport.height, viewport).coerceIn(0f, pageHeight),
    )
    return area.takeIf { it.width >= 1f && it.height >= 1f }
}
