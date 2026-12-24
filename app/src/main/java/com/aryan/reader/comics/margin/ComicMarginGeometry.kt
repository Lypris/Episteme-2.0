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

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** A rectangle in dp. */
internal data class MarginRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * What the page and the commands have to share: the reader's size and system bars, the parts the
 * user keeps ([hasTop], [hasBottom]), the tabs, and the width / height of the page shown. Without
 * [pageRatio] (a zoomed page, a double page, a vertical scroll) the whole view steps back.
 */
internal data class ComicMarginSpace(
    val width: Float,
    val height: Float,
    val statusBar: Float,
    val navigationBar: Float,
    val tabs: Float,
    val hasTop: Boolean,
    val hasBottom: Boolean,
    val pageRatio: Float?,
    val pageCount: Int,
)

/**
 * The page a step back, with the commands written in its margin. [source] is the page as it is
 * read and [target] where it goes, [scale] times smaller; all in dp.
 */
internal data class ComicMarginGeometry(
    val source: MarginRect,
    val target: MarginRect,
    val scale: Float,
    /** The margin on the left and under the rail's ends. */
    val side: Float,
    /** The height of the title and the tabs, status bar included. */
    val top: Float,
    /** The width of the tools on the right. */
    val tools: Float,
    /** The height of the page number and the rail, navigation bar included. */
    val bottom: Float,
    val rail: PageRail,
) {
    val offsetX: Float get() = target.left - source.left * scale
    val offsetY: Float get() = target.top - source.top * scale
}

internal const val MARGIN_TITLE_HEIGHT = 60f
internal const val MARGIN_LABEL_HEIGHT = 48f
private const val MARGIN_RAIL_FOOT = 16f
private const val COMPACT_WIDTH = 600f
private const val SHORT_HEIGHT = 600f

internal fun comicMarginGeometry(space: ComicMarginSpace): ComicMarginGeometry {
    val compact = min(space.width, space.height) < COMPACT_WIDTH
    val side = if (compact) 16f else 26f
    val tools = if (compact) 72f else 92f
    val top = space.statusBar + space.tabs + if (space.hasTop) MARGIN_TITLE_HEIGHT else side / 2
    val rail = pageRail(
        width = space.width - 2 * side,
        pageCount = space.pageCount,
        maxRows = if (space.height < SHORT_HEIGHT) 1 else if (space.height < 900f) 2 else 3,
    )
    val bottom = space.navigationBar +
        if (space.hasBottom) MARGIN_LABEL_HEIGHT + rail.height + MARGIN_RAIL_FOOT else side / 2

    val source = space.pageRatio?.let { fittedPage(space.width, space.height, it) }
        ?: MarginRect(0f, 0f, space.width, space.height)
    val room = MarginRect(side, top, space.width - tools, max(top + 1f, space.height - bottom))
    val scale = min(1f, min(room.width / source.width, room.height / source.height)).coerceAtLeast(0.1f)
    val width = source.width * scale
    val height = source.height * scale
    val left = room.left + (room.width - width) / 2
    // A page as wide as its room leaves more height than it needs: it stays near the title.
    val topOfPage = room.top + max(0f, room.height - height) / 3
    return ComicMarginGeometry(
        source, MarginRect(left, topOfPage, left + width, topOfPage + height), scale, side, top, tools, bottom, rail,
    )
}

/** Where a page of [ratio] stands when it is fitted and centred in the reader. */
internal fun fittedPage(width: Float, height: Float, ratio: Float): MarginRect {
    val pageWidth = min(width, height * ratio)
    val pageHeight = min(height, width / ratio)
    val left = (width - pageWidth) / 2
    val top = (height - pageHeight) / 2
    return MarginRect(left, top, left + pageWidth, top + pageHeight)
}

/**
 * The rail: the album as rows of miniature pages, in reading order. When the pages are too many to
 * be drawn apart, a cell stands for [pagesPerCell] of them.
 */
internal data class PageRail(
    val pageCount: Int,
    val columns: Int,
    val rows: Int,
    val pitchX: Float,
    val pitchY: Float,
    val cellWidth: Float,
    val cellHeight: Float,
    val pagesPerCell: Int,
) {
    val cellCount: Int get() = ceil(pageCount / pagesPerCell.toFloat()).toInt()
    val height: Float get() = if (rows == 0) 0f else pitchY * (rows - 1) + cellHeight
    val width: Float get() = if (columns == 0) 0f else pitchX * (columns - 1) + cellWidth

    fun cellOf(page: Int): Int = page.coerceIn(0, max(0, pageCount - 1)) / pagesPerCell

    /** The place of [cell]; a manga's rail starts from the right. */
    fun cellRect(cell: Int, rightToLeft: Boolean): MarginRect {
        val column = cell % columns
        val left = if (rightToLeft) width - cellWidth - column * pitchX else column * pitchX
        val top = cell / columns * pitchY
        return MarginRect(left, top, left + cellWidth, top + cellHeight)
    }

    /** The page under a finger, the closest one when it is between or beyond the cells. */
    fun pageAt(x: Float, y: Float, rightToLeft: Boolean): Int {
        if (pageCount <= 0) return 0
        val gap = pitchX - cellWidth
        val along = (if (rightToLeft) width - x else x) + gap / 2
        val row = floor((y + (pitchY - cellHeight) / 2) / pitchY).toInt().coerceIn(0, rows - 1)
        val position = (along / pitchX).coerceIn(0f, columns - 0.001f)
        val cell = row * columns + position.toInt()
        val within = ((position - position.toInt()) * pagesPerCell).toInt()
        return (cell * pagesPerCell + within).coerceIn(0, pageCount - 1)
    }
}

private const val CELL_WIDTH = 23.5f
private const val CELL_GAP = 5.4f
private const val CELL_RATIO = 1.4f
private const val ROW_GAP = 9f
private const val MIN_PITCH = 6f

internal fun pageRail(width: Float, pageCount: Int, maxRows: Int): PageRail {
    if (pageCount <= 0 || width <= 0f) return PageRail(0, 0, 0, 1f, 1f, 0f, 0f, 1)
    val roomy = floor((width + CELL_GAP) / (CELL_WIDTH + CELL_GAP)).toInt().coerceAtLeast(1)
    if (pageCount <= roomy * maxRows) {
        val columns = min(roomy, pageCount)
        // Full rows reach the right margin.
        val pitch = if (pageCount > roomy) (width - CELL_WIDTH) / max(1, roomy - 1) else CELL_WIDTH + CELL_GAP
        return PageRail(
            pageCount, columns, ceil(pageCount / columns.toFloat()).toInt(),
            pitch, CELL_WIDTH * CELL_RATIO + ROW_GAP, CELL_WIDTH, CELL_WIDTH * CELL_RATIO, 1,
        )
    }
    val mostColumns = floor(width / MIN_PITCH).toInt().coerceAtLeast(1)
    val pagesPerCell = ceil(pageCount / (mostColumns * maxRows).toFloat()).toInt().coerceAtLeast(1)
    val cells = ceil(pageCount / pagesPerCell.toFloat()).toInt()
    val columns = ceil(cells / maxRows.toFloat()).toInt()
    val pitch = width / columns
    val cellWidth = pitch * 0.8f
    val cellHeight = (cellWidth * CELL_RATIO).coerceAtLeast(16f)
    return PageRail(
        pageCount, columns, ceil(cells / columns.toFloat()).toInt(),
        pitch, cellHeight + ROW_GAP * 0.8f, cellWidth, cellHeight, pagesPerCell,
    )
}
