package com.aryan.reader.comics.favorites

import com.aryan.reader.FileType
import com.aryan.reader.data.RecentFileItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritePagesTest {
    private fun page(book: String, page: Int, addedAt: Long = 1L, series: String? = null, title: String = "") =
        FavoritePage(book, page, addedAt, title = title, series = series)

    private fun book(id: String, title: String, series: String? = null, deleted: Boolean = false) = RecentFileItem(
        bookId = id, uriString = null, type = FileType.CBZ, displayName = "$id.cbz", timestamp = 1,
        title = title, seriesName = series, isDeleted = deleted,
    )

    @Test fun pagesSurviveTheFile() {
        val pages = listOf(
            FavoritePage("content://a/b c", 12, 30L, "Largo Winch", "T1 · L'Héritier", "Largo Winch", "La chute \"!\"", 0.75f),
            FavoritePage("b", 0, 20L),
        )

        assertEquals(FavoritePagesFile(pages, damaged = false), parseFavoritePages(serializeFavoritePages(pages)))
        assertEquals(FavoritePagesFile(emptyList(), damaged = false), parseFavoritePages(serializeFavoritePages(emptyList())))
    }

    @Test fun aCorruptFileIsReportedAsSuch() {
        listOf("", "not json", "{\"pages\":", "{\"version\":1}", "[]").forEach {
            assertEquals(it, FavoritePagesFile(emptyList(), damaged = true), parseFavoritePages(it))
        }
    }

    @Test fun theReadableEntriesOfADamagedFileAreKept() {
        val text = """{"version":1,"pages":[{"bookId":"a","page":3,"addedAt":5},{"page":1},"x",{"bookId":"b","page":-2}]}"""
        val file = parseFavoritePages(text)

        assertTrue(file.damaged)
        assertEquals(listOf(FavoritePage("a", 3, 5L)), file.pages)
    }

    @Test fun mergingKeepsWhatIsThereAndPutsTheLatestFirst() {
        val noted = page("a", 1, addedAt = 10).copy(note = "note")
        val merged = mergeFavoritePages(listOf(noted), listOf(page("a", 1, addedAt = 50), page("a", 2, addedAt = 30)))

        assertEquals(listOf(page("a", 2, addedAt = 30), noted), merged)
    }

    @Test fun idsAreSafeFileNames() {
        val id = favoritePageId("content://docs/Séries/../a b.cbz", 4)

        assertTrue(id, id.matches(Regex("[0-9a-f]{32}-4")))
        assertNotEquals(id, favoritePageId("content://docs/Séries/../a b.cbz", 5))
        assertNotEquals(favoritePageId("a", 1), favoritePageId("b", 1))
    }

    @Test fun captionsFollowTheLibraryAndOutliveIt() {
        val gone = page("gone", 1, title = "Old title")
        val deleted = page("deleted", 1, title = "Kept title")
        val pages = withCurrentCaptions(
            listOf(page("a", 1), gone, deleted),
            listOf(book("a", "The Album"), book("deleted", "Other", deleted = true)),
        )

        assertEquals("The Album", pages[0].title)
        assertEquals(listOf(gone, deleted), pages.drop(1))
    }

    @Test fun groupsAreTheSeriesThenTheSingleAlbums() {
        val groups = favoriteGroups(
            listOf(page("a", 1, series = "Thorgal"), page("b", 1, series = "Thorgal"), page("c", 1, title = "blast"), page("d", 1)),
        )

        assertEquals(listOf(FavoriteGroup("blast", 1), FavoriteGroup("Thorgal", 2)), groups)
    }

    @Test fun sharedImagesHaveAPlainName() {
        val name = favoriteShareName(FavoritePage("a", 11, 1L, "Largo Winch", "T1 · L'Héritier"))

        assertEquals("Largo_Winch_T1_L_Heritier_p12.jpg", name)
        assertEquals("page_p1.jpg", favoriteShareName(FavoritePage("a", 0, 1L)))
        assertFalse(favoriteShareName(FavoritePage("a", 0, 1L, "x".repeat(300))).length > 120)
    }
}
