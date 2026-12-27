package com.aryan.reader.comics.paper

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.aryan.reader.shared.ReaderTheme
import com.aryan.reader.shared.pdf.PdfReverseColorMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PagePaperTest {
    private val white = 0xFFFFFFFF.toInt()
    private val cream = 0xFFF0E2C2.toInt()
    private val red = 0xFFC03020.toInt()

    private fun page(color: (x: Int, y: Int) -> Int) = measurePagePaper(IntArray(96 * 130) { color(it % 96, it / 96) }, 96, 130)!!

    @Test fun thePaperIsReadAroundTheDrawing() {
        val paper = page { x, y -> if (x in 6..89 && y in 6..123) red else cream }
        assertEquals(cream, paper.whole)
        assertEquals(cream, paper.top)
        assertEquals(cream, paper.bottom)
    }

    @Test fun theShadowOfTheScanIsLeftOut() {
        val paper = page { x, y -> if (x == 0 || y == 0 || x == 95 || y == 129) 0xFF202020.toInt() else white }
        assertEquals(white, paper.whole)
    }

    @Test fun aDrawingThatFillsThePageHasNoPaper() {
        val paper = page { x, y -> (0xFF shl 24) or ((x * 37 % 256) shl 16) or ((y * 91 % 256) shl 8) or (x * y % 256) }
        assertNull(paper.whole)
        assertNull(paper.top)
        assertNotNull(paper.topDrawing)
    }

    @Test fun oneEdgeCanHavePaperWithoutTheOthers() {
        val paper = page { x, y -> if (y < 10) white else (0xFF shl 24) or ((x * 37 % 256) shl 16) or ((y * 91 % 256) shl 8) }
        assertEquals(white, paper.top)
        assertNull(paper.bottom)
    }

    @Test fun theAlbumsPaperIsTheOneMostPagesShare() {
        val pages = listOf(page { _, _ -> red }, page { _, _ -> white }, page { _, _ -> 0xFFFAFAFA.toInt() }, page { _, _ -> white })
        assertEquals(white, albumPaper(pages))
        assertNull(albumPaper(emptyList()))
    }

    @Test fun aPictureTooSmallSaysNothing() {
        assertNull(measurePagePaper(IntArray(16) { white }, 4, 4))
        assertNull(measurePagePaper(IntArray(10) { white }, 96, 130))
    }

    @Test fun aPageWithoutPaperTakesTheAlbums() {
        val art = page { x, y -> (0xFF shl 24) or ((x * 37 % 256) shl 16) or ((y * 91 % 256) shl 8) }
        val paper = ComicPaper(mapOf(0 to page { _, _ -> cream }, 1 to art), { it }, { it })
        assertEquals(cream, paper.background(0)!!.toArgb())
        assertEquals(cream, paper.background(1)!!.toArgb())
        assertEquals("not measured yet", cream, paper.background(9)!!.toArgb())
        assertNotNull(paper.gap(0))
        assertNull(ComicPaper(emptyMap(), { it }, { it }).background(0))
        assertNull(ComicPaper(emptyMap(), { it }, { it }).gap(0))
    }

    @Test fun thePaperFollowsTheReadersTheme() {
        val sepia = ReaderTheme("sepia", "Sepia", Color(0xFFF4ECD8), Color(0xFF5B4636), false)
        val follow = themedPaper(sepia, PdfReverseColorMode.RGB)!!
        assertEquals(sepia.backgroundColor.toArgb(), follow(Color.White).toArgb())
        assertEquals(sepia.textColor.toArgb(), follow(Color.Black).toArgb())
        val reverse = ReaderTheme("reverse", "Reverse", Color.Unspecified, Color.Unspecified, true)
        assertEquals(Color.Black.toArgb(), themedPaper(reverse, PdfReverseColorMode.RGB)!!(Color.White).toArgb())
        assertNull(themedPaper(reverse, PdfReverseColorMode.LIGHTNESS))
        val none = ReaderTheme("no_theme", "None", Color.Unspecified, Color.Unspecified, false)
        assertEquals(cream, themedPaper(none, PdfReverseColorMode.RGB)!!(Color(cream)).toArgb())
    }
}
