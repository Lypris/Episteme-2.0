package com.aryan.reader.whitebear

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.room.Room
import com.aryan.reader.FileType
import com.aryan.reader.data.AppDatabase
import com.aryan.reader.data.COVER_CACHE_DIR
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.data.RecentFilesRepository
import com.aryan.reader.data.toRecentFileEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException

/** PNG covers are drawn again from the books, and a book is never left without a cover. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoverRedrawTest {

    private val context: Application = RuntimeEnvironment.getApplication()
    private lateinit var db: AppDatabase
    private lateinit var repository: RecentFilesRepository
    private lateinit var covers: File

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repository = RecentFilesRepository(context, db)
        covers = File(context.filesDir, COVER_CACHE_DIR).apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        covers.deleteRecursively()
    }

    private fun bitmap(color: Int) =
        Bitmap.createBitmap(60, 80, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    private fun book(id: String, folder: String? = "content://folder", format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG): File {
        val file = File(covers, "$id.png")
        file.outputStream().use { bitmap(Color.RED).compress(format, 90, it) }
        val item = RecentFileItem(
            bookId = id,
            uriString = "content://folder/$id",
            type = FileType.CBZ,
            displayName = "$id.cbz",
            timestamp = 7L,
            coverImagePath = file.absolutePath,
            title = "Title $id",
            author = null,
            lastPage = 12,
            sourceFolderUri = folder,
        )
        runBlocking { db.recentFileDao().insertOrUpdateFile(item.toRecentFileEntity()) }
        return file
    }

    private fun row(id: String) = runBlocking { db.recentFileDao().getFileByBookId(id)!! }

    private fun redraw(since: Long = 0, draw: suspend (RecentFileItem) -> Bitmap?) =
        runBlocking { CoverCacheCompactor.redraw(covers, since, repository, draw) }

    @Test
    fun `the book gets a new jpeg, the png goes and the rest of the row stays`() {
        val old = book("a")
        val before = row("a")

        assertEquals(1, redraw { bitmap(Color.BLUE) })

        val after = row("a")
        assertFalse(old.exists())
        assertTrue(after.coverImagePath!!.endsWith(".jpg"))
        assertTrue(Color.blue(BitmapFactory.decodeFile(after.coverImagePath).getPixel(30, 40)) > 240)
        assertEquals(before.copy(coverImagePath = after.coverImagePath, folderCoverMetadataParsed = true), after)
    }

    @Test
    fun `a cover that cannot be drawn again stays`() {
        val broken = book("broken")
        val gone = book("gone")
        book("fine")

        assertEquals(1, redraw { if (it.bookId == "broken") throw IOException() else if (it.bookId == "gone") null else bitmap(Color.BLUE) })

        assertTrue(broken.exists() && gone.exists())
        assertEquals(gone.absolutePath, row("gone").coverImagePath)
    }

    @Test
    fun `jpeg covers and books outside the folders are not drawn again`() {
        book("jpeg", format = Bitmap.CompressFormat.JPEG)
        book("imported", folder = null)

        assertEquals(0, redraw { error("not expected: ${it.bookId}") })
    }

    @Test
    fun `a cover replaced meanwhile wins`() {
        val old = book("a")
        val other = File(covers, "other.jpg").apply { writeText("newer") }

        val redrawn = redraw {
            db.recentFileDao().replaceCoverPath("a", old.absolutePath, other.absolutePath)
            bitmap(Color.BLUE)
        }

        assertEquals(0, redrawn)
        assertEquals(other.absolutePath, row("a").coverImagePath)
        assertEquals("the unused drawing is removed", setOf("a.png", "other.jpg"), covers.list()!!.toSet())
    }
}
