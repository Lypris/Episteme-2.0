package com.aryan.reader.pdf

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.aryan.reader.shared.PdfReaderTool
import com.aryan.reader.whitebear.WhiteBearSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhiteBearPdfNightTest {
    private val yellow = WhiteBearSlot.PDF_NIGHT_TEXT.defaultArgb
    private val dark = Color(0xFF1B1B1F)
    private val light = Color(0xFFE4E2E6)

    @Test
    fun `the default yellow is for the black-yellow theme only`() {
        assertEquals(yellow, whiteBearNightText(yellow, blackYellow = true, themeTexts = listOf(dark, light)))
        assertEquals(light.toArgb(), whiteBearNightText(yellow, blackYellow = false, themeTexts = listOf(dark, light)))
        assertEquals(light.toArgb(), whiteBearNightText(yellow, blackYellow = false, themeTexts = listOf(light, dark)))
    }

    @Test
    fun `a colour chosen by hand is kept under every theme`() {
        val chosen = 0xFF80C0FF.toInt()
        assertEquals(chosen, whiteBearNightText(chosen, blackYellow = false, themeTexts = listOf(dark, light)))
    }

    @Test
    fun `the comic menu offers two pages but no night mode`() {
        assertFalse(comicMenuShows(PdfReaderTool.NIGHT_MODE, emptySet(), canSplit = true))
        assertTrue(comicMenuShows(PdfReaderTool.TWO_PAGES, emptySet(), canSplit = true))
    }
}
