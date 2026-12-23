package com.aryan.reader.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MarkAsReadThresholdTest {
    @Test
    fun `mark as read is offered from 90 percent until the book is finished`() {
        assertFalse(canMarkAsRead(null))
        assertFalse(canMarkAsRead(0f))
        assertFalse(canMarkAsRead(89f))
        assertFalse(canMarkAsRead(89.99f))
        assertTrue(canMarkAsRead(90f))
        assertTrue(canMarkAsRead(95f))
        assertTrue(canMarkAsRead(99.9f))
        assertFalse(canMarkAsRead(100f))
    }

    @Test
    fun `page of a 10 page album crosses the threshold on page 9`() {
        // pdfReadingProgressPercentage counts the current page as read: page index 8 of 10 = 90%.
        assertFalse(canMarkAsRead(pdfReadingProgressPercentage(pageIndex = 7, totalPages = 10)))
        assertTrue(canMarkAsRead(pdfReadingProgressPercentage(pageIndex = 8, totalPages = 10)))
        assertFalse(canMarkAsRead(pdfReadingProgressPercentage(pageIndex = 9, totalPages = 10)))
    }

    @Test
    fun `an unfinished book stores the progress of the page as before`() {
        assertEquals(42f, progressKeepingFinished(storedProgress = null, newProgress = 42f))
        assertEquals(89f, progressKeepingFinished(storedProgress = 50f, newProgress = 89f))
        assertEquals(92f, progressKeepingFinished(storedProgress = 91f, newProgress = 92f))
        assertEquals(100f, progressKeepingFinished(storedProgress = 95f, newProgress = 100f))
    }

    @Test
    fun `a finished or marked book stays finished on its last pages`() {
        assertEquals(100f, progressKeepingFinished(storedProgress = 100f, newProgress = 90f))
        assertEquals(100f, progressKeepingFinished(storedProgress = 100f, newProgress = 96f))
        assertEquals(100f, progressKeepingFinished(storedProgress = 100f, newProgress = 100f))
    }

    @Test
    fun `going back under 90 percent of a finished book stores the real progress`() {
        assertEquals(89f, progressKeepingFinished(storedProgress = 100f, newProgress = 89f))
        assertEquals(10f, progressKeepingFinished(storedProgress = 100f, newProgress = 10f))
    }

    @Test
    fun `a comic marked as read counts as completed in the library filters`() {
        val atNinety = comic(progress = 90f)
        val marked = comic(progress = progressKeepingFinished(READ_COMPLETE_PERCENT, newProgress = 90f))
        val completed = LibraryFilters(readStatus = ReadStatusFilter.COMPLETED)
        val inProgress = LibraryFilters(readStatus = ReadStatusFilter.IN_PROGRESS)

        assertEquals(listOf(marked), applyLibraryFilters(listOf(atNinety, marked), completed))
        assertEquals(listOf(atNinety), applyLibraryFilters(listOf(atNinety, marked), inProgress))
        assertEquals(100, progressPercentValue(marked.progressPercentage))
    }

    private fun comic(progress: Float) = BookItem(
        id = "comic-$progress",
        path = "/books/album-$progress.cbz",
        type = FileType.CBZ,
        displayName = "album.cbz",
        timestamp = 1L,
        progressPercentage = progress,
    )
}
