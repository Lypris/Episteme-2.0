package com.aryan.reader.whitebear

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JxlImagesTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun recognisesBareCodestream() {
        assertTrue(JxlImages.isJxl(bytes(0xFF, 0x0A, 0xFA, 0x00)))
    }

    @Test
    fun recognisesContainer() {
        val container = bytes(0x00, 0x00, 0x00, 0x0C, 0x4A, 0x58, 0x4C, 0x20, 0x0D, 0x0A, 0x87, 0x0A, 0x00)
        assertTrue(JxlImages.isJxl(container))
    }

    @Test
    fun rejectsOtherFormats() {
        assertFalse(JxlImages.isJxl(bytes(0xFF, 0xD8, 0xFF, 0xE0))) // JPEG
        assertFalse(JxlImages.isJxl(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))) // PNG
        assertFalse(JxlImages.isJxl(bytes(0x00, 0x00, 0x00, 0x1C, 0x66, 0x74, 0x79, 0x70, 0x61, 0x76, 0x69, 0x66))) // AVIF
        assertFalse(JxlImages.isJxl(ByteArray(0)))
    }

    @Test
    fun onlyLooksAtTheBytesRead() {
        // A short read must not match on stale buffer content.
        val buffer = bytes(0xFF, 0x0A, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        assertFalse(JxlImages.isJxl(buffer, length = 1))
        assertTrue(JxlImages.isJxl(buffer, length = 2))
        val truncatedContainer = bytes(0x00, 0x00, 0x00, 0x0C, 0x4A, 0x58, 0x4C, 0x20, 0x0D, 0x0A, 0x87, 0x0A)
        assertFalse(JxlImages.isJxl(truncatedContainer, length = 11))
    }
}
