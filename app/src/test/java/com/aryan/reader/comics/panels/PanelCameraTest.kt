package com.aryan.reader.comics.panels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelCameraTest {
    private val viewport = PanelViewport(1000f, 2000f)

    @Test
    fun `a panel is centred and fills the screen up to the margin`() {
        val view = fitPanelView(PanelRect(0.5f, 0.5f, 1f, 0.75f), 1000f, 1000f, viewport, margin = 50f)
        assertEquals(1.8f, view.scale, 0.001f)
        assertEquals(50f, view.toScreenX(500f, viewport), 0.01f)
        assertEquals(950f, view.toScreenX(1000f, viewport), 0.01f)
        assertEquals(1000f, view.toScreenY(625f, viewport), 0.01f)
    }

    @Test
    fun `a tiny panel is not enlarged without limit`() {
        val view = fitPanelView(PanelRect(0.5f, 0.5f, 0.51f, 0.51f), 1000f, 1000f, viewport, margin = 0f)
        assertEquals(5f, view.scale, 0.001f)
    }

    @Test
    fun `cutouts move the centre`() {
        val notched = viewport.copy(insetTop = 100f)
        val view = fitPanelView(FULL_PAGE, 1000f, 1000f, notched, margin = 0f)
        assertEquals(1050f, view.toScreenY(500f, notched), 0.01f)
    }

    @Test
    fun `a travel moves the edges of the view in straight lines`() {
        val from = PanelView(500f, 500f, 1f)
        val to = PanelView(100f, 200f, 4f)
        assertEquals(from, lerp(from, to, 0f))
        assertEquals(to, lerp(from, to, 1f))
        val middle = lerp(from, to, 0.5f)
        val expected = (from.toPageX(0f, viewport) + to.toPageX(0f, viewport)) / 2
        assertEquals(expected, middle.toPageX(0f, viewport), 0.01f)
    }

    @Test
    fun `a pinch keeps the point under the fingers`() {
        val rest = PanelView(500f, 500f, 1f)
        val view = transformPanelView(rest, rest, 1000f, 1000f, viewport, 600f, 1100f, 20f, -10f, 2f)
        assertEquals(2f, view.scale, 0.001f)
        assertEquals(600f, view.toPageX(620f, viewport), 0.01f)
        assertEquals(600f, view.toPageY(1090f, viewport), 0.01f)
    }

    @Test
    fun `zoom and pan stay within bounds`() {
        val rest = PanelView(500f, 500f, 1f)
        val far = transformPanelView(rest, rest, 1000f, 1000f, viewport, 500f, 1000f, 90000f, 0f, 100f)
        assertEquals(5f, far.scale, 0.001f)
        assertEquals(0f, far.centerX, 0.001f)
        val small = transformPanelView(rest, rest, 1000f, 1000f, viewport, 500f, 1000f, 0f, 0f, 0.01f)
        assertEquals(0.6f, small.scale, 0.001f)
    }

    @Test
    fun `the visible area stops at the page`() {
        val area = visiblePageArea(PanelView(500f, 500f, 2f), 1000f, 1000f, viewport)!!
        assertEquals(PanelRect(250f, 0f, 750f, 1000f), area)
        assertNull(visiblePageArea(PanelView(-5000f, 500f, 2f), 1000f, 1000f, viewport))
        assertTrue(area.contains(300f, 10f))
    }
}
