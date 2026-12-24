package com.aryan.reader.comics.margin

import com.aryan.reader.comics.journal.ReadingSession
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.FileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemainingTimeTest {
    private fun session(book: String, pages: Int, msPerPage: Long) = ReadingSession(
        "$book$pages", book, book, null, 1L, 2L, pages * msPerPage, 0, pages - 1, "0-${pages - 1}", 48, false,
    )

    @Test fun theAlbumsOwnPaceComesFirst() {
        val sessions = listOf(session("a", 10, 40_000), session("b", 40, 20_000))
        assertEquals(40_000L, readingPaceMs(sessions, "a"))
        assertEquals((10 * 40_000L + 40 * 20_000L) / 50, readingPaceMs(sessions, "new"))
    }

    @Test fun tooLittleReadingSaysNothing() {
        assertNull(readingPaceMs(emptyList(), "a"))
        assertNull(readingPaceMs(listOf(session("a", 4, 40_000)), "a"))
        assertNull("leafed through", readingPaceMs(listOf(session("a", 30, 500)), "a"))
    }

    @Test fun timeIsRoundedAsOneWouldSayIt() {
        val minutes = mapOf(0.2 to 1, 1.0 to 1, 6.6 to 7, 9.0 to 10, 14.0 to 15, 22.0 to 20, 27.0 to 30, 41.0 to 40, 52.0 to 50, 64.0 to 60, 95.0 to 90, 121.0 to 120)
        minutes.forEach { (exact, said) -> assertEquals("$exact min", said, roughMinutes((exact * 60_000).toLong())) }
    }

    @Test fun theTitleOfTheAlbumLeadsAndItsSeriesFollows() {
        fun book(name: String, series: String?, index: Double?) = RecentFileItem(
            bookId = name, uriString = null, type = FileType.CBZ, displayName = name, timestamp = 0L,
            coverImagePath = null, title = null, author = null, seriesName = series, seriesIndex = index,
        )
        assertEquals(
            "Traque en haute altitude" to "Buck Danny 61",
            comicHeading(book("Buck Danny - T61 - Traque en haute altitude (Zumbiehl) (Dupuis).cbz", "Buck Danny", 61.0)),
        )
        assertEquals("Notes" to "", comicHeading(book("Notes.cbz", null, null)))
    }
}
