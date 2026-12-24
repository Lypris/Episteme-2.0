package com.aryan.reader.comics.panels

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelSequenceTest {
    // An 11" tablet at density 2, and a phone at density 3.
    private val portrait = PanelViewport(1800f, 2880f, 2f)
    private val landscape = PanelViewport(2880f, 1800f, 2f)
    private val phone = PanelViewport(1080f, 2340f, 3f)

    private val strip = PanelRect(0.05f, 0.05f, 0.95f, 0.30f)
    private val left = PanelRect(0.05f, 0.35f, 0.48f, 0.95f)
    private val right = PanelRect(0.52f, 0.35f, 0.95f, 0.95f)
    private val panels = listOf(strip, left, right)

    private fun steps(
        panels: List<PanelRect>,
        viewport: PanelViewport,
        whole: Boolean = false,
        rightToLeft: Boolean = false,
        width: Float = 1400f,
        height: Float = 2000f,
    ) = buildPanelSteps(panels, width, height, viewport, whole, rightToLeft)

    @Test
    fun `whole page then each panel in order`() {
        val steps = steps(panels, portrait, whole = true)
        assertEquals(PanelStepKind.WHOLE_PAGE, steps.first().kind)
        assertEquals(listOf(-1, 0, 1, 2), steps.map { it.panelIndex })
        assertEquals(panels, steps.drop(1).map { it.frame })
    }

    @Test
    fun `a page without panels, or with a single one, is shown whole`() {
        for (found in listOf(emptyList(), listOf(strip))) {
            assertEquals(listOf(PanelStepKind.WHOLE_PAGE), steps(found, portrait).map { it.kind })
            assertEquals(listOf(PanelStepKind.WHOLE_PAGE), steps(found, phone, whole = true).map { it.kind })
        }
    }

    @Test
    fun `a page taller than the screen is read going down with an overlap`() {
        val steps = steps(emptyList(), landscape)
        assertEquals(3, steps.size)
        assertTrue(steps.all { it.kind == PanelStepKind.PAGE_PART && it.lit == FULL_PAGE && it.frame.width == 1f })
        assertEquals(0f, steps.first().frame.top, 0.001f)
        assertEquals(1f, steps.last().frame.bottom, 0.001f)
        steps.zipWithNext { a, b -> assertTrue(b.frame.top < a.frame.bottom - 0.02f) }
        assertEquals(4, steps(emptyList(), landscape, whole = true).size)
    }

    @Test
    fun `a wide panel is split on a phone only, in reading order`() {
        val onPhone = steps(panels, phone).filter { it.panelIndex == 0 }
        assertEquals(listOf(PanelStepKind.PANEL_PART, PanelStepKind.PANEL_PART), onPhone.map { it.kind })
        assertTrue(onPhone[0].frame.left < onPhone[1].frame.left)
        assertTrue(onPhone.all { it.lit == strip })
        assertEquals(strip.right, onPhone[1].frame.right, 0.0001f)

        val manga = steps(panels, phone, rightToLeft = true).filter { it.panelIndex == 0 }
        assertTrue(manga[0].frame.left > manga[1].frame.left)
        assertEquals(1, steps(panels, portrait).count { it.panelIndex == 0 })
    }

    @Test
    fun `a double page in portrait is read one half after the other`() {
        val steps = steps(emptyList(), portrait, width = 2800f, height = 2000f)
        assertEquals(2, steps.size)
        assertEquals(0f, steps[0].frame.left, 0.0001f)
        assertEquals(1f, steps[1].frame.right, 0.0001f)
        assertEquals(1, steps(emptyList(), landscape, width = 2800f, height = 2000f).size)
    }

    @Test
    fun `an unknown screen size still gives a step`() {
        assertEquals(1, steps(panels, PanelViewport.None).size)
    }

    @Test
    fun `next goes through the steps, the pages, then ends`() {
        assertEquals(PanelMove.Step(1), nextPanelMove(page = 0, step = 0, stepCount = 3, pageCount = 2))
        assertEquals(PanelMove.Page(1, atEnd = false), nextPanelMove(page = 0, step = 2, stepCount = 3, pageCount = 2))
        assertEquals(PanelMove.Finished, nextPanelMove(page = 1, step = 2, stepCount = 3, pageCount = 2))
    }

    @Test
    fun `previous lands on the end of the page before`() {
        assertEquals(PanelMove.Step(0), previousPanelMove(page = 1, step = 1))
        assertEquals(PanelMove.Page(0, atEnd = true), previousPanelMove(page = 1, step = 0))
        assertEquals(PanelMove.None, previousPanelMove(page = 0, step = 0))
    }

    @Test
    fun `the current panel is found again after a change`() {
        val old = steps(panels, portrait, whole = true)[2]
        val without = steps(panels, portrait, whole = false)
        assertEquals(old.lit, without[matchPanelStep(old, without)].lit)

        val reversed = steps(listOf(strip, right, left), portrait, rightToLeft = true)
        assertEquals(2, matchPanelStep(old, reversed))

        val secondHalf = steps(panels, phone).first { it.part == 1 }
        val rotated = steps(panels, portrait)
        assertEquals(strip, rotated[matchPanelStep(secondHalf, rotated)].lit)
        assertEquals(0, matchPanelStep(null, rotated))
        assertEquals(0, matchPanelStep(old, steps(emptyList(), portrait)))
    }

    @Test
    fun `tap zones follow the reading direction`() {
        assertEquals(PanelTapZone.PREVIOUS, panelTapZone(100f, 1000f, false))
        assertEquals(PanelTapZone.CONTROLS, panelTapZone(500f, 1000f, false))
        assertEquals(PanelTapZone.NEXT, panelTapZone(700f, 1000f, false))
        assertEquals(PanelTapZone.NEXT, panelTapZone(100f, 1000f, true))
        assertEquals(PanelTapZone.CONTROLS, panelTapZone(500f, 1000f, true))
        assertEquals(PanelTapZone.PREVIOUS, panelTapZone(900f, 1000f, true))
    }

    @Test
    fun `progress ends full`() {
        assertEquals(1f, panelAlbumProgress(page = 9, step = 3, stepCount = 4, pageCount = 10), 0.0001f)
        assertEquals(0.05f, panelAlbumProgress(page = 0, step = 1, stepCount = 4, pageCount = 10), 0.0001f)
        assertEquals(0f, panelAlbumProgress(page = 0, step = 0, stepCount = 0, pageCount = 0), 0f)
    }
}
