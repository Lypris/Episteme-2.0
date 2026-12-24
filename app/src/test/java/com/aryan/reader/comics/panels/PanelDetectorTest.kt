package com.aryan.reader.comics.panels

import java.util.Random
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelDetectorTest {

    private class Rect(val left: Int, val top: Int, val right: Int, val bottom: Int)

    /** A page of [w] x [h] pixels; the "drawings" are noisy mid-tones with some shapes, never the paper colour. */
    private class Page(val w: Int = 750, val h: Int = 1000, val paper: Int = 0xFFFFFF) {
        val pixels = IntArray(w * h) { 0xFF000000.toInt() or paper }
        private val random = Random(7)

        fun set(x: Int, y: Int, color: Int) {
            if (x in 0 until w && y in 0 until h) pixels[y * w + x] = 0xFF000000.toInt() or color
        }

        fun fill(r: Rect, color: Int) {
            for (y in r.top until r.bottom) for (x in r.left until r.right) set(x, y, color)
        }

        fun panel(r: Rect, border: Int = 0x101010): Page {
            val base = 60 + random.nextInt(90)
            for (y in r.top until r.bottom) for (x in r.left until r.right) {
                val wave = (x / 17 + y / 23) % 3 * 18
                set(x, y, rgb(base + wave + random.nextInt(12), base + 20 + random.nextInt(12), 150 - wave))
            }
            frame(r, 2, border)
            return this
        }

        fun frame(r: Rect, size: Int, color: Int) {
            fill(Rect(r.left, r.top, r.right, r.top + size), color)
            fill(Rect(r.left, r.bottom - size, r.right, r.bottom), color)
            fill(Rect(r.left, r.top, r.left + size, r.bottom), color)
            fill(Rect(r.right - size, r.top, r.right, r.bottom), color)
        }

        /** A white bubble with an outline and lines of letters. */
        fun bubble(r: Rect): Page {
            fill(r, paper)
            frame(r, 2, 0x000000)
            var y = r.top + 8
            while (y < r.bottom - 12) {
                text(r.left + 8, r.right - 8, y)
                y += 12
            }
            return this
        }

        fun text(from: Int, to: Int, y: Int) {
            var x = from
            while (x < to - 5) {
                if (random.nextInt(6) != 0) {
                    fill(Rect(x, y, x + 2, y + 7), 0x202020)
                    fill(Rect(x, y + 3 * random.nextInt(3), x + 5, y + 3 * random.nextInt(3) + 1), 0x202020)
                }
                x += 7
            }
        }

        fun line(x0: Int, y0: Int, x1: Int, y1: Int, size: Int) {
            val steps = maxOf(abs(x1 - x0), abs(y1 - y0), 1)
            for (i in 0..steps) {
                val x = x0 + (x1 - x0) * i / steps
                val y = y0 + (y1 - y0) * i / steps
                fill(Rect(x, y, x + size, y + size), 0x080808)
            }
        }

        fun noise(amount: Int): Page {
            for (i in pixels.indices) {
                val p = pixels[i]
                val n = random.nextInt(2 * amount + 1) - amount
                pixels[i] = 0xFF000000.toInt() or rgb((p shr 16 and 255) + n, (p shr 8 and 255) + n, (p and 255) + n)
            }
            return this
        }

        fun detect(rightToLeft: Boolean = false) = PanelDetector.detect(pixels, w, h, rightToLeft)

        private fun rgb(r: Int, g: Int, b: Int) =
            (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    }

    private fun assertPanels(page: Page, expected: List<Rect>, rightToLeft: Boolean = false, slack: Int = 9) {
        val found = page.detect(rightToLeft)
        val text = found.joinToString("\n") {
            "${it.left * page.w}, ${it.top * page.h}, ${it.right * page.w}, ${it.bottom * page.h}"
        }
        assertEquals("panels:\n$text", expected.size, found.size)
        for ((e, f) in expected.zip(found)) {
            val good = abs(f.left * page.w - e.left) <= slack && abs(f.top * page.h - e.top) <= slack &&
                abs(f.right * page.w - e.right) <= slack && abs(f.bottom * page.h - e.bottom) <= slack
            assertTrue("expected ${e.left}, ${e.top}, ${e.right}, ${e.bottom} in order, panels:\n$text", good)
        }
    }

    private val strips = listOf(
        Rect(50, 60, 380, 340), Rect(390, 60, 700, 340),
        Rect(50, 350, 250, 640), Rect(260, 350, 480, 640), Rect(490, 350, 700, 640),
        Rect(50, 650, 700, 940),
    )

    private fun stripsPage(paper: Int = 0xFFFFFF, border: Int = 0x101010) =
        Page(paper = paper).also { p -> strips.forEach { p.panel(it, border) } }

    @Test
    fun `strips with white gutters are read row by row`() = assertPanels(stripsPage(), strips)

    @Test
    fun `right to left reverses each row`() =
        assertPanels(stripsPage(), listOf(strips[1], strips[0], strips[4], strips[3], strips[2], strips[5]), true)

    @Test
    fun `black gutters`() = assertPanels(stripsPage(paper = 0x050505, border = 0xA0A0A0), strips)

    @Test
    fun `yellowed noisy paper`() = assertPanels(stripsPage(paper = 0xE8D9B0).noise(9), strips)

    @Test
    fun `slightly rotated scan`() {
        val straight = stripsPage()
        val turned = Page()
        for (y in 0 until turned.h) for (x in 0 until turned.w) {
            // About 0.6 degree.
            val sx = x + (y - 500) / 95
            val sy = y - (x - 375) / 95
            if (sx in 0 until turned.w && sy in 0 until turned.h) turned.set(x, y, straight.pixels[sy * turned.w + sx])
        }
        assertPanels(turned, strips, slack = 18)
    }

    @Test
    fun `bubbles across the gutters do not join the panels`() {
        val page = stripsPage()
        page.bubble(Rect(330, 100, 450, 170))
        page.bubble(Rect(300, 600, 420, 690))
        assertEquals(6, page.detect().size)
    }

    @Test
    fun `lines of text in a caption are not gutters`() {
        val page = stripsPage()
        page.bubble(Rect(50, 350, 250, 480))
        page.bubble(Rect(50, 60, 380, 160))
        assertPanels(page, strips)
    }

    @Test
    fun `tall panel beside two stacked ones`() {
        val rects = listOf(
            Rect(50, 60, 360, 640), Rect(370, 60, 700, 345), Rect(370, 355, 700, 640), Rect(50, 650, 700, 940),
        )
        assertPanels(Page().also { p -> rects.forEach { p.panel(it) } }, rects)
    }

    @Test
    fun `stacked panels before the tall one that follows them`() {
        val rects = listOf(Rect(50, 60, 360, 480), Rect(50, 490, 360, 940), Rect(370, 60, 700, 940))
        assertPanels(Page().also { p -> rects.forEach { p.panel(it) } }, rects)
    }

    @Test
    fun `pinwheel layout without any crossing gutter`() {
        val rects = listOf(
            Rect(50, 60, 450, 340), Rect(460, 60, 700, 640), Rect(50, 350, 250, 940), Rect(260, 350, 450, 640),
            Rect(260, 650, 700, 940),
        )
        val found = Page().also { p -> rects.forEach { p.panel(it) } }.detect()
        assertEquals(5, found.size)
        assertTrue(found.first().left < 0.1f && found.first().top < 0.1f)
        assertTrue(found.last().right > 0.9f && found.last().bottom > 0.9f)
    }

    @Test
    fun `white frames laid over a large drawing come after it`() {
        val page = Page().panel(Rect(40, 40, 710, 960))
        val insets = listOf(Rect(90, 620, 270, 900), Rect(300, 620, 480, 900))
        for (r in insets) {
            page.fill(Rect(r.left - 4, r.top - 4, r.right + 4, r.bottom + 4), 0xFFFFFF)
            page.panel(r)
        }
        assertPanels(page, listOf(Rect(40, 40, 710, 960)) + insets)
    }

    @Test
    fun `page number and vignette in the margins are ignored`() {
        val page = stripsPage()
        page.text(360, 385, 965)
        page.fill(Rect(600, 15, 640, 45), 0x303030)
        assertPanels(page, strips)
    }

    @Test
    fun `wide note under the panels stays readable`() {
        val page = stripsPage()
        page.text(60, 690, 960)
        val bottom = page.detect().maxOf { it.bottom }
        assertTrue(bottom * page.h >= 966)
    }

    @Test
    fun `full bleed drawing gives no cut`() {
        val found = Page().panel(Rect(0, 0, 750, 1000)).detect()
        assertTrue(found.size <= 1)
        found.forEach { assertTrue(it.right - it.left > 0.95f && it.bottom - it.top > 0.95f) }
    }

    @Test
    fun `blank and unusable pages are empty`() {
        assertTrue(Page().detect().isEmpty())
        assertTrue(Page(paper = 0x000000).noise(4).detect().isEmpty())
        assertTrue(PanelDetector.detect(IntArray(0), 0, 0, false).isEmpty())
        assertTrue(PanelDetector.detect(IntArray(10), 100, 100, false).isEmpty())
    }

    @Test
    fun `page of text is empty`() {
        val page = Page()
        for (y in 80 until 900 step 16) page.text(80, 670, y)
        assertTrue(page.detect().isEmpty())
    }

    @Test
    fun `line drawing on white paper without frames is empty`() {
        val page = Page(1000, 686)
        // A cockpit frame across the page, crossed by long strokes, with bare paper everywhere else.
        page.line(0, 210, 330, 0, 5)
        page.line(0, 235, 370, 0, 5)
        page.line(200, 0, 260, 150, 6)
        page.line(0, 420, 640, 680, 5)
        page.line(330, 0, 999, 520, 3)
        page.line(120, 600, 999, 250, 3)
        page.line(430, 685, 760, 120, 4)
        page.line(60, 60, 60, 420, 4)
        val random = Random(3)
        repeat(140) {
            val x = random.nextInt(900)
            val y = random.nextInt(600)
            page.line(x, y, x + random.nextInt(120) - 40, y + random.nextInt(120) - 40, 1 + random.nextInt(3))
        }
        assertTrue(page.detect().isEmpty())
    }

    @Test
    fun `panels stay inside the page and large pages are accepted`() {
        val small = stripsPage()
        val big = IntArray(small.w * 3 * small.h * 3) { i ->
            small.pixels[i / (small.w * 3) / 3 * small.w + i % (small.w * 3) / 3]
        }
        val found = PanelDetector.detect(big, small.w * 3, small.h * 3, false)
        assertEquals(6, found.size)
        found.forEach { assertTrue(it.left >= 0f && it.top >= 0f && it.right <= 1f && it.bottom <= 1f) }
    }
}
