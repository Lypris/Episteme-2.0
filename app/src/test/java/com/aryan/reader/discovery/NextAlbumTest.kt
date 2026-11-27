package com.aryan.reader.discovery

import com.aryan.reader.FileType
import com.aryan.reader.data.RecentFileItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextAlbumTest {
    private fun book(
        name: String,
        series: String? = null,
        index: Double? = null,
        folder: String = "BD",
        type: FileType = FileType.CBZ,
        available: Boolean = true,
    ) = RecentFileItem(
        bookId = "$folder/$name", uriString = "content://library/Books/$folder/$name", type = type,
        displayName = name, timestamp = 1, seriesName = series, seriesIndex = index, isAvailable = available,
    )

    private fun next(current: RecentFileItem, vararg others: RecentFileItem) =
        nextAlbum(current, listOf(current, *others))?.bookId

    @Test fun theNextVolumeFollowsAndAGapIsSteppedOver() {
        val one = book("a.cbz", "Blacksad", 1.0)
        val two = book("b.cbz", "Blacksad", 2.0)
        val five = book("c.cbz", "Blacksad", 5.0)
        assertEquals(two.bookId, next(one, five, two))
        assertEquals(five.bookId, next(two, one, five))
        assertNull(next(five, one, two))
    }

    @Test fun booksWithoutMetadataAreNumberedByTheirFileName() {
        val fifteen = book("Alix Senator - T15 - Les Cercles (Mangin).cbz", folder = "Alix Senator")
        val sixteen = book("Alix Senator - T16 - L'Atlantide (Mangin).cbz", folder = "Alix Senator")
        assertEquals(sixteen.bookId, next(fifteen, sixteen))
    }

    @Test fun intégralesAndSpecialsAreNotTheNextVolume() {
        val one = book("Lady S - T01 - Titre.cbz", "Lady S.", 1.0)
        val omnibus = book("Lady S - INT T02 - Intégrale 2.cbz", "Lady S.", 2.0)
        val special = book("Lady S - HS - Dossier.cbz", "Lady S.", 1000.0)
        val three = book("Lady S - T03 - Titre.cbz", "Lady S.", 3.0)
        assertEquals(three.bookId, next(one, omnibus, special, three))
        assertNull(next(special, one, three))
        val firstOmnibus = book("Lady S - INT T01 - Intégrale 1.cbz", "Lady S.", 1.0)
        assertEquals(omnibus.bookId, next(firstOmnibus, one, omnibus, three))
    }

    @Test fun theEditionStoredBesideTheCurrentOneWins() {
        val one = book("a.cbz", "Gaston", 1.0, folder = "Couleur")
        val elsewhere = book("b.cbz", "Gaston", 2.0, folder = "Autre")
        val beside = book("c.cbz", "Gaston", 2.0, folder = "Couleur")
        assertEquals(beside.bookId, next(one, elsewhere, beside))
    }

    @Test fun otherSeriesNovelsAndMissingFilesAreIgnored() {
        val one = book("a.cbz", "Gaston", 1.0)
        assertNull(next(one,
            book("b.cbz", "Spirou", 2.0),
            book("c.epub", "Gaston", 2.0, type = FileType.EPUB),
            book("d.cbz", "Gaston", 2.0, available = false),
        ))
        assertNull(next(book("novel.epub", "Gaston", 1.0, type = FileType.EPUB), book("e.cbz", "Gaston", 2.0)))
        assertNull(next(book("loose.cbz"), one))
    }

    @Test fun articlePlacementDoesNotSplitASeries() {
        val one = book("a.cbz", "Les Nombrils", 1.0)
        val two = book("b.cbz", "Nombrils (Les)", 2.0)
        assertEquals(two.bookId, next(one, two))
    }
}
