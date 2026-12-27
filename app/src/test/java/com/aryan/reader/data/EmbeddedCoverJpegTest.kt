package com.aryan.reader.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/** The cover a book carries is stored as JPEG whatever its own format. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EmbeddedCoverJpegTest {

    private val repository = RecentFilesRepository(RuntimeEnvironment.getApplication())

    private fun cover(format: Bitmap.CompressFormat, color: Int): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(60, 90, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(format, 90, it)
    }.toByteArray()

    private fun save(bytes: ByteArray, extension: String): File = runBlocking {
        File(repository.saveEmbeddedCoverToCache(bytes, Uri.parse("content://books/$extension"), extension, null)!!)
    }

    @Test
    fun `a png cover is stored as jpeg`() {
        val file = save(cover(Bitmap.CompressFormat.PNG, Color.rgb(200, 40, 40)), "png")

        assertTrue(isJpeg(file.readBytes()))
        assertEquals("jpg", file.extension)
        val stored = BitmapFactory.decodeFile(file.path)
        assertEquals(60 to 90, stored.width to stored.height)
        assertTrue(Color.red(stored.getPixel(30, 45)) > 190)
    }

    @Test
    fun `a transparent cover is laid on white, not on black`() {
        val file = save(cover(Bitmap.CompressFormat.PNG, Color.TRANSPARENT), "png")

        assertTrue(Color.green(BitmapFactory.decodeFile(file.path).getPixel(30, 45)) > 245)
    }

    @Test
    fun `a jpeg cover is kept byte for byte`() {
        val bytes = cover(Bitmap.CompressFormat.JPEG, Color.BLUE)

        assertArrayEquals(bytes, save(bytes, "jpeg").readBytes())
    }
}
