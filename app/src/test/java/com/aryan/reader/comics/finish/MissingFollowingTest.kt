package com.aryan.reader.comics.finish

import com.aryan.reader.FileType
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.discovery.ComicAlbum
import com.aryan.reader.discovery.GapKind
import com.aryan.reader.discovery.SeriesGap
import com.aryan.reader.discovery.SeriesGaps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MissingFollowingTest {
    private fun book(name: String, index: Double? = null) = RecentFileItem(
        bookId = name, uriString = "content://library/$name", type = FileType.CBZ, displayName = name, timestamp = 1,
        seriesName = "Blacksad", seriesIndex = index)

    private fun gaps(vararg tomes: Pair<String, GapKind>) = SeriesGaps(
        tomes.map { (tome, kind) -> SeriesGap(ComicAlbum("https://x/$tome", title = "Titre $tome", tome = tome), kind) }, 3, 9)

    @Test fun theVolumeRightAfterIsNamedWhenItIsMissing() {
        val gaps = gaps("5" to GapKind.MISSING, "3" to GapKind.MISSING, "1" to GapKind.MISSING)
        val gap = missingFollowing(book("b.cbz", 2.0), book("d.cbz", 4.0), gaps)
        assertEquals("T3 · Titre 3", missingLabel(gap!!))
        assertEquals("5", missingFollowing(book("d.cbz", 4.0), null, gaps)?.album?.tome)
        assertNull(missingFollowing(book("a.cbz", 1.0), book("b.cbz", 2.0), gaps))
        assertNull(missingFollowing(book("e.cbz", 6.0), null, gaps))
    }

    @Test fun volumesToComeAndIntégralesAreLeftOut() {
        assertNull(missingFollowing(book("b.cbz", 2.0), null, gaps("3" to GapKind.UPCOMING)))
        assertNull(missingFollowing(book("Blacksad - INT T01 - Intégrale 1.cbz", 1.0), null, gaps("2" to GapKind.MISSING)))
    }
}
