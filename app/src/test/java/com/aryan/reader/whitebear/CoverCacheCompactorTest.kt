package com.aryan.reader.whitebear

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverCacheCompactorTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var covers: File

    @Before
    fun setUp() {
        covers = temporaryFolder.newFolder("cover_cache")
    }

    /** A grainy scan: PNG stores the grain at great cost, like a real cover. */
    private fun cover(name: String, alpha: Int = 255, format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG): File {
        val random = Random(name.hashCode())
        val pixels = IntArray(120 * 160) {
            val grain = random.nextInt(24)
            Color.argb(alpha, 180 + grain, 60 + grain, 30 + grain)
        }
        val bitmap = Bitmap.createBitmap(pixels, 120, 160, Bitmap.Config.ARGB_8888)
        return File(covers, name).apply {
            outputStream().use { bitmap.compress(format, 90, it) }
            setLastModified(OLD)
        }
    }

    private fun File.isJpeg() = readBytes().let { it[0] == 0xFF.toByte() && it[1] == 0xD8.toByte() }

    @Test
    fun `a png cover becomes a smaller jpeg at the same path`() {
        val file = cover("a.png")
        val before = file.length()

        assertEquals(1, CoverCacheCompactor.compact(covers, since = 0))

        assertTrue(file.isJpeg())
        assertTrue(file.length() < before)
        assertEquals("the pruner and the next pass read the date", OLD, file.lastModified())
        assertEquals("no temporary file left", listOf("a.png"), covers.list()!!.toList())
        val decoded = BitmapFactory.decodeFile(file.path)
        assertEquals(120 to 160, decoded.width to decoded.height)
        assertTrue(abs(Color.red(decoded.getPixel(60, 80)) - 192) < 20)
    }

    @Test
    fun `a second pass finds nothing left to do`() {
        cover("a.png")
        CoverCacheCompactor.compact(covers, since = 0)

        assertEquals(0, CoverCacheCompactor.compact(covers, since = 0))
    }

    @Test
    fun `covers with real transparency, jpegs and broken files stay byte for byte`() {
        val files = listOf(
            cover("translucent.png", alpha = 120),
            cover("photo.jpg", format = Bitmap.CompressFormat.JPEG),
            File(covers, "broken.png").apply {
                writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2)); setLastModified(OLD)
            },
            File(covers, "empty.png").apply { createNewFile(); setLastModified(OLD) },
        )
        val before = files.map { it.readBytes() }

        assertEquals(0, CoverCacheCompactor.compact(covers, since = 0))

        files.zip(before).forEach { (file, bytes) -> assertArrayEquals(file.name, bytes, file.readBytes()) }
        assertEquals(files.size, covers.list()!!.size)
    }

    @Test
    fun `covers older than the last complete pass are not read again`() {
        cover("a.png")

        assertEquals(0, CoverCacheCompactor.compact(covers, since = OLD + 1))
        assertEquals(1, CoverCacheCompactor.compact(covers, since = OLD))
    }

    @Test
    fun `a pass that is told to stop leaves the rest for the next one`() {
        cover("a.png"); cover("b.png"); cover("c.png")
        var left = 2

        assertEquals(2, CoverCacheCompactor.compact(covers, since = 0) { left-- > 0 })
        assertEquals(1, CoverCacheCompactor.compact(covers, since = 0))
    }

    @Test
    fun `a missing folder is fine`() {
        assertEquals(0, CoverCacheCompactor.compact(File(covers, "none"), since = 0))
    }

    private companion object {
        const val OLD = 1_790_000_000_000L
    }
}
