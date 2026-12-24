package com.aryan.reader.comics.favorites

import com.aryan.reader.pdf.ReaderDocument
import com.aryan.reader.pdf.ReaderPage
import io.legere.pdfiumandroid.api.Bookmark
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicLong

class FavoritePagesStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = AtomicLong(1_000L)
    private val json get() = File(folder.root, "favorites.json")

    private object NoDocument : ReaderDocument {
        override suspend fun getPageCount() = 0
        override suspend fun openPage(pageIndex: Int): ReaderPage? = null
        override suspend fun getTableOfContents() = emptyList<Bookmark>()
        override fun close() = Unit
    }

    private fun store(saveImage: suspend (ReaderDocument, Int, File) -> Float? = { _, _, target ->
        target.writeText("image")
        0.5f
    }) = FavoritePagesStore(folder.root, scope, clock::incrementAndGet, saveImage)

    @After fun tearDown() = scope.cancel()

    @Test fun aStarredPageIsSavedWithItsImage() = runBlocking {
        val store = store()
        store.toggle(NoDocument, "a", 3).join()

        val page = store.pages.value.single()
        assertEquals(0.5f, page.aspectRatio)
        assertTrue(store.imageFile(page).isFile)

        val reopened = store()
        reopened.loaded.first { it }
        assertEquals(listOf(page), reopened.pages.value)
    }

    @Test fun startingWithAStarKeepsTheSavedPages() = runBlocking {
        json.writeText(serializeFavoritePages(listOf(FavoritePage("old", 1, 1L))))

        val store = store()
        store.toggle(NoDocument, "new", 2).join()

        assertEquals(listOf("new", "old"), store.pages.value.map { it.bookId })
        assertEquals(store.pages.value, parseFavoritePages(json.readText()).pages)
    }

    @Test fun unstarringDeletesTheImage() = runBlocking {
        val store = store()
        store.toggle(NoDocument, "a", 3).join()
        val image = store.imageFile(store.pages.value.single())
        store.toggle(NoDocument, "a", 3).join()

        assertTrue(store.pages.value.isEmpty())
        assertFalse(image.exists())
    }

    @Test fun aPageUnstarredWhileItsImageIsDrawnLeavesNothing() = runBlocking {
        val drawing = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val store = store { _, _, target ->
            drawing.complete(Unit)
            finish.await()
            target.writeText("image")
            0.5f
        }
        val starring = store.toggle(NoDocument, "a", 3)
        drawing.await()
        store.toggle(NoDocument, "a", 3).join()
        finish.complete(Unit)
        starring.join()

        assertTrue(store.pages.value.isEmpty())
        assertEquals(emptyList<String>(), File(folder.root, "favorites").list().orEmpty().toList())
    }

    @Test fun aRemovalCanBeUndone() = runBlocking {
        val store = store()
        store.toggle(NoDocument, "a", 3).join()
        val page = store.pages.value.single()

        store.remove(page).join()
        assertTrue(store.pages.value.isEmpty())
        store.restore(page).join()
        store.discardImage(page).join()
        assertEquals(listOf(page), store.pages.value)
        assertTrue(store.imageFile(page).isFile)

        store.remove(page).join()
        store.discardImage(page).join()
        assertFalse(store.imageFile(page).exists())
    }

    @Test fun aMissingImageIsDrawnAtTheNextOccasion() = runBlocking {
        json.writeText(serializeFavoritePages(listOf(FavoritePage("a", 1, 1L), FavoritePage("b", 1, 1L))))
        val store = store()
        store.completeImages(NoDocument, "a").join()

        assertEquals(mapOf("a" to 0.5f, "b" to 0f), store.pages.value.associate { it.bookId to it.aspectRatio })
    }

    @Test fun aCorruptFileIsKeptAside() = runBlocking {
        json.writeText("{ broken")
        val store = store()
        store.toggle(NoDocument, "a", 3).join()

        assertEquals(1, store.pages.value.size)
        val aside = folder.root.listFiles().orEmpty().single { it.name.startsWith("favorites.json.damaged-") }
        assertEquals("{ broken", aside.readText())
        assertEquals(store.pages.value, parseFavoritePages(json.readText()).pages)
    }
}
