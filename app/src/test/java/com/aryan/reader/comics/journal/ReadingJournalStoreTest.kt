package com.aryan.reader.comics.journal

import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.BitSet

class ReadingJournalStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val file by lazy { File(folder.root, "comics/journal.jsonl") }
    private val clock = object : JournalClock {
        override fun wall() = 1_000_000L
        override fun elapsed() = 1_000_000L
    }

    private fun store() = ReadingJournalStore(file, Dispatchers.Unconfined, clock)
    private fun session(id: String, start: Long = 900_000, ms: Long = 60_000, finished: Boolean = false) = ReadingSession(
        id, "book-$id", "L'album \"$id\"\nligne 2", if (id == "a") null else "Série", start, start + ms, ms, 0, 5, "0-3,5", 48, finished)

    @Test fun sessionsSurviveARestart() {
        val first = store()
        first.record(session("a"))
        first.record(session("b", start = 950_000))
        val again = store()
        assertTrue(again.loaded.value)
        assertEquals(listOf(session("a"), session("b", start = 950_000)), again.sessions.value)
        assertEquals(5, again.sessions.value.first().pagesSeen)
    }

    @Test fun aGrowingSessionKeepsItsLastLineAndTheFileIsCompacted() {
        val store = store()
        (1..5).forEach { store.record(session("a", ms = it * 60_000L)) }
        assertEquals(1, store.sessions.value.size)
        assertEquals(5, file.readLines().size)
        assertEquals(300_000L, store().sessions.value.single().durationMs)
        assertEquals(1, file.readLines().size)
    }

    @Test fun unreadableLinesAreSkippedButKept() {
        store().record(session("a"))
        file.appendText("not json\n{\"id\":\"x\"}\n")
        store().record(session("b"))
        // A line cut short by a crash, without its end.
        file.appendText("{\"id\":\"c\",\"bo")
        val store = store()
        assertEquals(listOf("a", "b"), store.sessions.value.map { it.id })
        store.record(session("d"))
        assertEquals(listOf("a", "b", "d"), store().sessions.value.map { it.id })
        val lines = file.readLines()
        assertTrue(lines.containsAll(listOf("not json", "{\"id\":\"x\"}", "{\"id\":\"c\",\"bo")))
    }

    @Test fun aFinishedSessionStaysFinished() {
        val store = store()
        store.record(session("a", finished = true))
        store.record(session("a", ms = 120_000))
        assertTrue(store().sessions.value.single().finished)
    }

    @Test fun markingAsReadFinishesARecentSessionOnly() {
        val store = store()
        store.record(session("a", start = 100_000))
        store.record(session("b", start = 900_000))
        store.markFinished("book-a")
        store.markFinished("book-b")
        store.markFinished("unknown")
        assertEquals(listOf(false, true), store().sessions.value.map { it.finished })
    }

    @Test fun clearingErasesTheFile() {
        val store = store()
        store.record(session("a"))
        store.clear()
        assertTrue(store.sessions.value.isEmpty())
        assertFalse(file.exists())
        assertTrue(store().sessions.value.isEmpty())
    }

    @Test fun pageRangesRoundTrip() {
        val pages = BitSet().apply { set(0, 13); set(14); set(20, 22) }
        assertEquals("0-12,14,20-21", encodePages(pages))
        assertEquals(pages, decodePages("0-12,14,20-21"))
        assertEquals("", encodePages(BitSet()))
        assertTrue(decodePages("").isEmpty)
        assertNull(ReadingSession.parse(session("a").copy(pageRanges = "9-2").toLine()))
    }
}
