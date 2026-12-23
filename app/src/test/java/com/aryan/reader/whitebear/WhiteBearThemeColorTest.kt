package com.aryan.reader.whitebear

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** With the black-yellow theme off, no item may keep a colour of its own palette. */
class WhiteBearThemeColorTest {
    private val dark = darkColorScheme(primary = Color(0xFFB0C6FF), secondary = Color(0xFFC0C6DC), tertiary = Color(0xFFE0BBDD))
    private val light = lightColorScheme(primary = Color(0xFF445E91), secondary = Color(0xFF575E71), tertiary = Color(0xFF715573))

    @Test
    fun `every role is a colour of the chosen theme`() {
        listOf(dark, light).forEach { scheme ->
            val allowed = colorsOf(scheme)
            WhiteBearSlot.entries.forEach { slot ->
                val color = whiteBearThemeColor(slot, scheme)
                assertTrue("$slot is not from the theme", color in allowed)
                if (slot.defaultArgb == 0xFFFFFF00.toInt()) assertTrue("$slot stays yellow", color != Color.Yellow)
            }
        }
    }

    @Test
    fun `the three reading states stay distinct`() {
        listOf(dark, light).forEach { scheme ->
            val states = listOf(WhiteBearSlot.FILTER_UNREAD, WhiteBearSlot.FILTER_READING, WhiteBearSlot.FILTER_FINISHED)
            assertEquals(3, states.map { whiteBearThemeColor(it, scheme) }.toSet().size)
        }
    }

    private fun colorsOf(s: ColorScheme) = setOf(
        s.primary, s.secondary, s.tertiary, s.error, s.background, s.surface, s.onSurface, s.onSurfaceVariant,
        s.outline, s.outlineVariant, s.secondaryContainer, s.onSecondaryContainer, s.surfaceContainerLow,
        s.surfaceContainer, s.surfaceContainerHigh, s.surfaceContainerHighest,
    )
}
