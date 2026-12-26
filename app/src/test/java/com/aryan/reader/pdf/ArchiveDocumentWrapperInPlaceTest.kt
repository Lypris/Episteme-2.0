package com.aryan.reader.pdf

import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A comic read where it is stored is the user's own file: closing it must never delete it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArchiveDocumentWrapperInPlaceTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun page(width: Int, height: Int): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private fun comic(vararg pages: Pair<String, ByteArray>): File =
        temporaryFolder.newFile("album.cbz").also { file ->
            ZipOutputStream(file.outputStream()).use { zip ->
                pages.forEach { (name, bytes) ->
                    zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
                }
            }
        }

    @Test
    fun `closing a comic read in place leaves the file alone`() = runBlocking {
        val file = comic("1.png" to page(20, 30))
        val before = file.readBytes()

        val document = ArchiveDocumentWrapper.readInPlace(file.path)!!
        assertEquals(1, document.getPageCount())
        document.close()

        assertTrue(file.isFile)
        assertTrue(before.contentEquals(file.readBytes()))
    }

    @Test
    fun `closing a comic read from its private copy deletes the copy`() {
        val copy = comic("1.png" to page(20, 30))

        ArchiveDocumentWrapper(copy).close()

        assertFalse(copy.exists())
    }

    @Test
    fun `a zip without pages is not opened in place`() {
        assertNull(ArchiveDocumentWrapper.readInPlace(comic("notes.txt" to ByteArray(4)).path))
    }

    @Test
    fun `an archive that is not a zip falls back to the copy`() {
        val rar = temporaryFolder.newFile("album.cbr").apply { writeText("not a zip archive") }

        assertNull(ArchiveDocumentWrapper.openInPlace(RuntimeEnvironment.getApplication(), Uri.fromFile(rar)))
        assertTrue(rar.isFile)
    }

    @Test
    fun `pages are measured in natural order, a corrupt one stays square`() = runBlocking {
        val file = comic("10.png" to page(40, 20), "2.png" to page(20, 40), "11.png" to ByteArray(9))

        val document = ArchiveDocumentWrapper.readInPlace(file.path)!!

        assertEquals(0.5f, document.getPageAspectRatio(0))
        assertEquals(2f, document.getPageAspectRatio(1))
        assertEquals(1f, document.getPageAspectRatio(2))
        assertNull(document.getPageAspectRatio(9))
        document.close()
    }
}
