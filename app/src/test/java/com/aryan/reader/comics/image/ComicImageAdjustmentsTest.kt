package com.aryan.reader.comics.image

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicImageAdjustmentsTest {
    private val identity = FloatArray(20) { if (it % 6 == 0) 1f else 0f }

    private fun apply(adjustments: ComicImageAdjustments, r: Float, g: Float, b: Float): List<Float> {
        val m = comicImageColorMatrix(adjustments)
        return (0..2).map { row ->
            (m[row * 5] * r + m[row * 5 + 1] * g + m[row * 5 + 2] * b + m[row * 5 + 4]).coerceIn(0f, 255f)
        }
    }

    @Test
    fun `neutral adjustments change nothing`() {
        assertArrayEquals(identity, comicImageColorMatrix(ComicImageAdjustments()), 0.0001f)
        assertTrue(ComicImageAdjustments().isNeutral)
        assertFalse(ComicImageAdjustments(warmth = 0.1f).isNeutral)
        assertNull(ComicImageAdjustments().toColorFilter())
    }

    @Test
    fun `alpha is never touched`() {
        val matrix = comicImageColorMatrix(ComicImageAdjustments(0.5f, -0.5f, 1f, -1f, 1f))
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 1f, 0f), matrix.copyOfRange(15, 20), 0f)
    }

    @Test
    fun `cleaning turns yellowed paper white and faded ink black`() {
        val cleaned = ComicImageAdjustments(paperCleaning = 1f)
        assertTrue(apply(cleaned, 240f, 226f, 194f).all { it > 254f })
        assertTrue(apply(cleaned, 14f, 14f, 14f).all { it < 1f })
    }

    @Test
    fun `no saturation gives greys`() {
        val (r, g, b) = apply(ComicImageAdjustments(saturation = -1f), 200f, 40f, 90f)
        assertEquals(r, g, 0.01f)
        assertEquals(g, b, 0.01f)
    }

    @Test
    fun `contrast pivots around the middle grey`() {
        val strong = ComicImageAdjustments(contrast = 1f)
        assertEquals(127.5f, apply(strong, 127.5f, 127.5f, 127.5f)[0], 0.01f)
        assertTrue(apply(strong, 200f, 200f, 200f)[0] > 200f)
        assertTrue(apply(strong, 50f, 50f, 50f)[0] < 50f)
    }

    @Test
    fun `warmth takes blue away and cold takes red away`() {
        val warm = apply(ComicImageAdjustments(warmth = 1f), 255f, 255f, 255f)
        assertTrue(warm[0] == 255f && warm[0] > warm[1] && warm[1] > warm[2])
        val cold = apply(ComicImageAdjustments(warmth = -1f), 255f, 255f, 255f)
        assertTrue(cold[2] == 255f && cold[2] > cold[1] && cold[1] > cold[0])
    }

    @Test
    fun `darkening keeps black and the evening preset is dim and warm`() {
        assertEquals(listOf(0f, 0f, 0f), apply(ComicImageAdjustments(brightness = -1f), 0f, 0f, 0f))
        val (r, _, b) = apply(ComicImagePreset.EVENING.adjustments, 255f, 255f, 255f)
        assertTrue(r < 200f && b < r)
    }

    @Test
    fun `stored values come back, damaged ones do not`() {
        val value = ComicImageAdjustments(0.1f, -0.2f, 0.3f, -0.4f, 0.5f)
        assertEquals(value, ComicImageAdjustments.decode(value.encode()))
        assertNull(ComicImageAdjustments.decode(null))
        assertNull(ComicImageAdjustments.decode("1;2;x;4;5"))
        assertNull(ComicImageAdjustments.decode("1;2;3"))
        assertNull(ComicImageAdjustments.decode("NaN;0;0;0;0"))
        assertEquals(1f, ComicImageAdjustments.decode("9;0;0;0;-3")!!.brightness, 0f)
    }
}
