package com.aryan.reader.shared.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InkIconsTest {
    @Test
    fun everyDrawingIsAPathInItsGrid() {
        InkIconPaths.forEach { (name, path) ->
            assertTrue(PathParser().parsePathString(path).toNodes().size > 3, name)
            val numbers = Regex("""-?\d+(\.\d+)?""").findAll(path.substringBefore("Z")).map { it.value.toFloat() }.take(2).toList()
            assertTrue(numbers.all { it in 0f..960f }, "$name starts at $numbers")
        }
    }

    @Test
    fun everyAliasLeadsToADrawing() {
        InkIconAliases.forEach { (alias, name) -> assertNotNull(InkIconPaths[name], "$alias -> $name") }
    }

    @Test
    fun theAppsOwnIconsExist() {
        with(InkIcons) {
            listOf(Panels, WholePage, Image, Tools, Library, Mosaic, Journal, Missing, Keep, Kept, StarBorder)
        }.forEach { assertTrue(it.name.startsWith("Ink."), it.name) }
    }

    @Test
    fun materialNamesFindTheirDrawing() {
        assertNotNull(inkIcon("ArrowBack"))
        assertNotNull(inkIcon("GridView"))
        assertNull(inkIcon("NoSuchIcon"))
        assertEquals("Ink.Home", Icons.Default.Home.name)
        assertTrue(Icons.AutoMirrored.Filled.ArrowBack.autoMirror)
    }
}
