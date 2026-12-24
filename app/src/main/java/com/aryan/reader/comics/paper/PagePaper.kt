package com.aryan.reader.comics.paper

import kotlin.math.abs

/**
 * The colour of a page's paper along its edges, as ARGB. An edge the drawing runs into has no
 * paper: it is null in [top], [bottom] and [whole], and only its middle colour is known.
 */
internal data class PagePaper(
    val top: Int?,
    val bottom: Int?,
    val whole: Int?,
    val topDrawing: Int,
    val bottomDrawing: Int,
)

/** Reads the edges of a page from a small picture of it, row by row; null when it is too small to tell. */
internal fun measurePagePaper(pixels: IntArray, width: Int, height: Int): PagePaper? {
    if (width < MIN_SIZE || height < MIN_SIZE || pixels.size < width * height) return null
    // One pixel in: the outermost ones often hold the shadow of the scan.
    val top = IntArray(width - 2) { pixels[width + it + 1] }
    val bottom = IntArray(width - 2) { pixels[width * (height - 2) + it + 1] }
    val left = IntArray(height - 2) { pixels[width * (it + 1) + 1] }
    val right = IntArray(height - 2) { pixels[width * (it + 1) + width - 2] }
    return PagePaper(
        top = paperOf(top),
        bottom = paperOf(bottom),
        whole = paperOf(top + bottom + left + right),
        topDrawing = middleOf(top),
        bottomDrawing = middleOf(bottom),
    )
}

/** The paper most of [pages] share, or null when none has any. */
internal fun albumPaper(pages: Collection<PagePaper>): Int? {
    val papers = pages.mapNotNull { it.whole }
    val best = papers.maxByOrNull { paper -> papers.count { near(it, paper) } } ?: return null
    return middleOf(papers.filter { near(it, best) }.toIntArray())
}

private fun paperOf(colors: IntArray): Int? {
    val middle = middleOf(colors)
    return middle.takeIf { colors.count { near(it, middle) } >= colors.size * PAPER_SHARE }
}

private fun middleOf(colors: IntArray): Int {
    fun channel(shift: Int) = colors.map { (it shr shift) and 0xFF }.sorted()[colors.size / 2] shl shift
    return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
}

private fun near(first: Int, second: Int): Boolean =
    (0..16 step 8).all { abs(((first shr it) and 0xFF) - ((second shr it) and 0xFF)) <= NEAR }

private const val MIN_SIZE = 8
private const val NEAR = 26
private const val PAPER_SHARE = 0.7f
