package com.aryan.reader.comics.finish

import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AlbumRatingsStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val file by lazy { File(folder.root, "comics/ratings.json") }
    private fun store() = AlbumRatingsStore(file, Dispatchers.Unconfined)

    @Test fun ratingsAreKeptAndCleared() {
        val store = store()
        store.rate("a", 4)
        store.rate("b", 9)
        assertEquals(mapOf("a" to 4, "b" to 5), store().ratings.value)
        store.rate("a", null)
        assertEquals(mapOf("b" to 5), store().ratings.value)
    }

    @Test fun anUnreadableFileIsSetAside() {
        file.parentFile!!.mkdirs()
        file.writeText("{\"a\": 4")
        val store = store()
        assertTrue(store.ratings.value.isEmpty())
        store.rate("b", 3)
        assertEquals(mapOf("b" to 3), store().ratings.value)
        val aside = file.parentFile!!.listFiles()!!.single { ".unreadable-" in it.name }
        assertEquals("{\"a\": 4", aside.readText())
    }
}
