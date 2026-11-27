package com.aryan.reader

import com.aryan.reader.data.RecentFileItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardModelsTest {
    private fun book(
        name: String,
        type: FileType = FileType.CBZ,
        progress: Float? = null,
        lastPage: Int? = null,
        series: String? = null,
        index: Double? = null,
        title: String? = null,
        author: String? = null,
    ) = RecentFileItem(
        bookId = name, uriString = "content://library/$name", type = type, displayName = name, timestamp = 1,
        progressPercentage = progress, lastPage = lastPage, seriesName = series, seriesIndex = index,
        title = title, author = author,
    )

    @Test fun aComicOnlyGlancedAtIsNotStarted() {
        val cover = book("cover.cbz", progress = 2f, lastPage = 0)
        val almost = book("almost.cbr", FileType.CBR, progress = 6.9f, lastPage = 2)
        val started = book("started.cb7", FileType.CB7, progress = 7f, lastPage = 3)
        val novel = book("novel.epub", FileType.EPUB, progress = 1f)

        val dashboard = dashboardBooks(listOf(cover, almost, started, novel), emptyMap())

        assertEquals(setOf(started.bookId, novel.bookId), dashboard.continuing.map { it.bookId }.toSet())
        assertEquals(
            listOf(cover.bookId, almost.bookId),
            filterUnifiedLibraryBooks(listOf(cover, almost, started, novel), UnifiedLibraryFilter.UNREAD, "").map { it.bookId },
        )
    }

    @Test fun aGlancedComicIsNotOfferedToContinue() {
        val glanced = book("glanced.cbz", progress = 3f).copy(timestamp = 50)
        val fresh = book("fresh.cbz")

        assertEquals(fresh.bookId, findContinueReadingBook(listOf(glanced, fresh))?.bookId)
        assertNull(findContinueReadingBook(listOf(glanced)))
    }

    @Test fun aGlancedComicCanStillBeSuggested() {
        val read = book("one.cbz", progress = 100f, series = "Alpha", index = 1.0)
        val glanced = book("two.cbz", progress = 3f, lastPage = 1, series = "Alpha", index = 2.0)

        assertTrue(dashboardBooks(listOf(read, glanced), emptyMap()).suggested.any { it.bookId == glanced.bookId })
    }

    @Test fun comicCaptionsTellTheVolumesOfASeriesApart() {
        val file = "Largo Winch - T01 - L'Héritier (Francq) (Dupuis).cbz"
        assertEquals(
            DashboardCaption("Largo Winch", "T1 · L'Héritier"),
            dashboardCaption(book(file, series = "Largo Winch", index = 1.0, title = file.removeSuffix(".cbz"))),
        )
        assertEquals(DashboardCaption("Alpha", "T3"), dashboardCaption(book("x.cbz", series = "Alpha", index = 3.0)))
        assertEquals(DashboardCaption("Trilogie", "T2"), dashboardCaption(book("Trilogie - Tome 2.cbz")))
        // Without a series or a title, the file name is shown without its extension.
        assertEquals(DashboardCaption("Album seul", ""), dashboardCaption(book("Album seul.cbz")))
        assertEquals(
            DashboardCaption("Album seul", ""),
            dashboardCaption(book("Album seul.cbz", title = "Album seul.cbz")),
        )
        assertEquals(
            DashboardCaption("Fondation", "Asimov"),
            dashboardCaption(book("f.epub", FileType.EPUB, title = "Fondation", author = "Asimov", series = "Fondation")),
        )
    }
}
