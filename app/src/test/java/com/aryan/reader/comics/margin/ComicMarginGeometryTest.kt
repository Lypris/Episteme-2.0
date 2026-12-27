package com.aryan.reader.comics.margin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicMarginGeometryTest {
    private fun space(
        width: Float = 717f, height: Float = 1148f, ratio: Float? = 0.72f, pages: Int = 48,
        top: Boolean = true, bottom: Boolean = true, tabs: Float = 0f,
    ) = ComicMarginSpace(width, height, 24f, 24f, tabs, top, bottom, ratio, pages)

    @Test fun nothingIsEverWrittenOnTheDrawing() {
        val screens = listOf(717f to 1148f, 1148f to 717f, 360f to 780f, 780f to 360f, 412f to 915f, 1280f to 800f)
        for ((width, height) in screens) for (ratio in listOf(0.5f, 0.72f, 1f, 1.44f, null)) for (pages in listOf(1, 48, 300, 2000)) {
            val space = space(width, height, ratio, pages, tabs = 40f)
            val geometry = comicMarginGeometry(space)
            val name = "$width x $height, ratio $ratio, $pages pages"
            assertTrue(name, geometry.target.left >= geometry.side - 0.1f)
            assertTrue(name, geometry.target.top >= geometry.top - 0.1f)
            assertTrue(name, geometry.target.right <= width - geometry.tools + 0.1f)
            assertTrue(name, geometry.target.bottom <= height - geometry.bottom + 0.1f)
            assertTrue(name, geometry.scale in 0.1f..1f)
        }
    }

    @Test fun thePageOnlyStepsBack() {
        val geometry = comicMarginGeometry(space())
        assertEquals(717f, geometry.source.width, 0.1f)
        assertTrue("scale ${geometry.scale}", geometry.scale in 0.75f..0.9f)
        // The transform takes the page exactly where the margin expects it.
        assertEquals(geometry.target.left, geometry.source.left * geometry.scale + geometry.offsetX, 0.01f)
        assertEquals(geometry.target.bottom, geometry.source.bottom * geometry.scale + geometry.offsetY, 0.01f)
    }

    @Test fun hiddenBarsLeaveTheirRoomToThePage() {
        val whole = comicMarginGeometry(space(width = 1148f, height = 717f))
        val withoutRail = comicMarginGeometry(space(width = 1148f, height = 717f, bottom = false))
        assertTrue(withoutRail.scale > whole.scale)
    }

    @Test fun aRailShowsEveryPageOnce() {
        for (width in listOf(328f, 665f, 1096f)) for (pages in listOf(1, 2, 23, 48, 97, 300, 2000)) for (rows in 1..3) {
            val rail = pageRail(width, pages, rows)
            val name = "$width dp, $pages pages, $rows rows: $rail"
            assertTrue(name, rail.rows <= rows)
            assertTrue(name, rail.width <= width + 0.1f)
            assertTrue(name, rail.columns * rail.rows >= rail.cellCount)
            assertEquals(name, rail.cellCount - 1, rail.cellOf(pages - 1))
        }
    }

    @Test fun aTouchOnAMiniatureGivesItsPage() {
        for (rightToLeft in listOf(false, true)) for (pages in listOf(5, 48, 300)) {
            val rail = pageRail(665f, pages, 3)
            for (page in 0 until pages step 3) {
                val rect = rail.cellRect(rail.cellOf(page), rightToLeft)
                val touched = rail.pageAt((rect.left + rect.right) / 2, (rect.top + rect.bottom) / 2, rightToLeft)
                assertEquals("page $page of $pages, rtl $rightToLeft", rail.cellOf(page), rail.cellOf(touched))
            }
        }
    }

    @Test fun aMangaStartsFromTheRight() {
        val rail = pageRail(665f, 48, 3)
        assertEquals(0, rail.pageAt(rail.width, 0f, rightToLeft = true))
        assertEquals(0, rail.pageAt(0f, 0f, rightToLeft = false))
    }

    @Test fun aTouchBeyondTheRailStaysInTheAlbum() {
        val rail = pageRail(665f, 48, 3)
        assertEquals(47, rail.pageAt(5000f, 5000f, rightToLeft = false))
        assertEquals(0, rail.pageAt(-50f, -50f, rightToLeft = false))
        assertEquals(0, pageRail(665f, 0, 3).pageAt(10f, 10f, rightToLeft = false))
    }

    @Test fun aVeryLongAlbumSharesItsCells() {
        val rail = pageRail(328f, 2000, 3)
        assertTrue(rail.pagesPerCell > 1)
        // Every page stays within a finger's reach, not only the first of each cell.
        val reached = (-1000..33800).map { rail.pageAt(it / 100f, 0f, rightToLeft = false) }.toSet()
        assertEquals((0 until rail.columns * rail.pagesPerCell).toSet(), reached)
    }
}
