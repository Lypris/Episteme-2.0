package com.aryan.reader.data

import com.aryan.reader.FileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A folder sync once emptied these fields for a whole library of comics. */
class FolderSyncKeepsComicFieldsTest {
    private val existing = RecentFileItem(
        bookId = "b", uriString = "u", type = FileType.CBZ, displayName = "Largo Winch - T01.cbz",
        timestamp = 20L, dateAddedTimestamp = 10L, coverImagePath = null,
        seriesNumber = "1", publicationDate = "1990", publisher = "Dupuis",
        writer = "Van Hamme", penciller = "Francq",
    )
    private val rebuilt = RecentFileItem(
        bookId = "b", uriString = "u", type = FileType.CBZ, displayName = "Largo Winch - T01.cbz",
        timestamp = 20L, coverImagePath = null,
    )

    @Test
    fun `an unchanged book comes out of the sync identical`() {
        // Identical also means it is not written again on every sync.
        assertEquals(existing, rebuilt.keepingFieldsUnknownToSync(existing, contentChanged = false))
    }

    @Test
    fun `a replaced file drops its comic info but keeps its date added`() {
        val result = rebuilt.keepingFieldsUnknownToSync(existing, contentChanged = true)
        assertEquals(10L, result.dateAddedTimestamp)
        assertNull(result.publisher)
        assertNull(result.writer)
    }

    @Test
    fun `a new book is left as it is`() {
        assertEquals(rebuilt, rebuilt.keepingFieldsUnknownToSync(null, contentChanged = false))
    }
}
