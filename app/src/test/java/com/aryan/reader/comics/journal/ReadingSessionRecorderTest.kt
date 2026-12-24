package com.aryan.reader.comics.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingSessionRecorderTest {
    private class FakeClock : JournalClock {
        var now = 1_000_000L
        /** The clock on the wall, set apart from the time that passes. */
        var shift = 1_700_000_000_000L
        override fun wall() = now + shift
        override fun elapsed() = now
    }

    private val clock = FakeClock()
    private val stored = LinkedHashMap<String, ReadingSession>()
    private var saves = 0
    private var ids = 0
    private val album = JournalBook("a", "T1 · Album", "Series")
    private val other = JournalBook("b", "Other", null)
    private val reader = Any()

    private fun recorder() = ReadingSessionRecorder(clock, recent = { id -> stored.values.lastOrNull { it.bookId == id } },
        save = { stored[it.id] = it; saves++ }, newId = { "s${ids++}" })

    private fun seconds(count: Int) { clock.now += count * 1000L }
    private fun minutes(count: Int) = seconds(count * 60)

    @Test fun readingTimeAndPagesAreCounted() {
        val recorder = recorder()
        val start = clock.wall()
        recorder.show(reader, album, 0, 0, 48)
        seconds(30)
        recorder.show(reader, album, 1, 1, 48)
        seconds(40)
        recorder.show(reader, album, 2, 3, 48)
        seconds(10)
        recorder.pause(reader)
        val session = stored.values.single()
        assertEquals(80_000L, session.durationMs)
        assertEquals(start, session.startedAt)
        assertEquals(clock.wall(), session.endedAt)
        assertEquals("0-3", session.pageRanges)
        assertEquals(4, session.pagesSeen)
        assertEquals(0, session.firstPage)
        assertEquals(3, session.lastPage)
        assertFalse(session.finished)
    }

    @Test fun aBookOnlyOpenedLeavesNoTrace() {
        val recorder = recorder()
        recorder.show(reader, album, 0, 0, 48)
        minutes(2)
        recorder.pause(reader)
        assertTrue("one page is not reading", stored.isEmpty())
        recorder.show(reader, other, 0, 0, 48)
        seconds(5)
        recorder.show(reader, other, 1, 1, 48)
        seconds(5)
        recorder.pause(reader)
        assertTrue("ten seconds are not reading", stored.isEmpty())
    }

    @Test fun timeInTheBackgroundIsNotReading() {
        val recorder = recorder()
        recorder.show(reader, album, 0, 1, 48)
        minutes(1)
        recorder.pause(reader)
        minutes(4)
        recorder.show(reader, album, 1, 1, 48)
        minutes(1)
        recorder.tick(reader)
        assertEquals(120_000L, stored.values.single().durationMs)
    }

    @Test fun anIdlePageCountsThreeMinutesAtMost() {
        val recorder = recorder()
        recorder.show(reader, album, 0, 1, 48)
        repeat(20) { seconds(15); recorder.tick(reader) }
        val idle = stored.values.single()
        assertEquals(MAX_IDLE_MS, idle.durationMs)
        assertEquals(idle.startedAt + MAX_IDLE_MS, idle.endedAt)
        val savesWhenIdle = saves
        repeat(10) { seconds(15); recorder.tick(reader) }
        assertEquals("nothing new to write", savesWhenIdle, saves)
    }

    @Test fun aPageTurnedLongAfterStartsAnotherSession() {
        val recorder = recorder()
        recorder.show(reader, album, 0, 1, 48)
        minutes(40)
        recorder.show(reader, album, 2, 2, 48)
        minutes(1)
        recorder.show(reader, album, 3, 3, 48)
        assertEquals(listOf(MAX_IDLE_MS, 60_000L), stored.values.map { it.durationMs })
        assertEquals(listOf("0-1", "2-3"), stored.values.map { it.pageRanges })
    }

    @Test fun reopeningWithinFiveMinutesGoesOnWithTheSession() {
        val recorder = recorder()
        recorder.show(reader, album, 0, 1, 48)
        minutes(1)
        recorder.pause(reader)
        minutes(4)
        val reopened = Any()
        recorder.show(reopened, album, 1, 1, 48)
        minutes(1)
        recorder.pause(reopened)
        assertEquals(1, stored.size)
        minutes(6)
        recorder.show(Any(), album, 1, 2, 48)
        minutes(1)
        recorder.show(Any(), album, 3, 3, 48)
        assertEquals(2, stored.size)
    }

    @Test fun aKilledProcessGoesOnWithTheStoredSession() {
        recorder().run {
            show(reader, album, 0, 1, 48)
            seconds(30)
            tick(reader)
        }
        minutes(1)
        val restarted = recorder()
        restarted.show(reader, album, 2, 2, 48)
        seconds(30)
        restarted.pause(reader)
        val session = stored.values.single()
        assertEquals(60_000L, session.durationMs)
        assertEquals("0-2", session.pageRanges)
    }

    @Test fun aReaderGoneLateDoesNotStopTheNextOne() {
        val recorder = recorder()
        recorder.show(reader, album, 0, 1, 48)
        minutes(1)
        val rotated = Any()
        recorder.show(rotated, album, 1, 1, 48)
        recorder.pause(reader)
        minutes(1)
        recorder.tick(rotated)
        assertEquals(120_000L, stored.values.single().durationMs)
    }

    @Test fun changingBooksSavesTheFirstOne() {
        val recorder = recorder()
        recorder.show(reader, album, 0, 1, 48)
        minutes(1)
        recorder.show(reader, other, 0, 1, 20)
        minutes(2)
        recorder.pause(reader)
        assertEquals(mapOf("a" to 60_000L, "b" to 120_000L), stored.values.associate { it.bookId to it.durationMs })
    }

    @Test fun readingOnToTheLastPageFinishesTheAlbumButAJumpDoesNot() {
        val recorder = recorder()
        recorder.show(reader, album, 10, 10, 48)
        seconds(2)
        recorder.show(reader, album, 47, 47, 48)
        assertTrue(stored.isEmpty())
        recorder.show(reader, album, 45, 45, 48)
        // A double page: the last page is the right one.
        recorder.show(reader, album, 46, 47, 48)
        assertTrue("kept however short", stored.values.single().finished)
    }

    @Test fun anAlbumOpenedOnItsLastPageIsNotFinishedAgain() {
        val recorder = recorder()
        recorder.show(reader, album, 47, 47, 48)
        minutes(1)
        recorder.pause(reader)
        assertTrue(stored.isEmpty())
    }

    @Test fun startingAgainAfterTheEndIsAnotherSession() {
        val recorder = recorder()
        recorder.show(reader, album, 46, 46, 48)
        recorder.show(reader, album, 47, 47, 48)
        seconds(5)
        recorder.show(reader, album, 0, 0, 48)
        minutes(1)
        recorder.show(reader, album, 1, 1, 48)
        assertEquals(listOf(true, false), stored.values.map { it.finished })
        assertNotEquals(stored.values.first().id, stored.values.last().id)
    }

    @Test fun markingAsReadFinishesTheRunningSession() {
        val recorder = recorder()
        assertFalse(recorder.finish("a"))
        recorder.show(reader, album, 44, 44, 48)
        seconds(30)
        assertTrue(recorder.finish("a"))
        assertFalse(recorder.finish("b"))
        assertTrue(stored.values.single().finished)
        assertEquals(30_000L, stored.values.single().durationMs)
    }

    @Test fun settingTheClockDoesNotChangeTheTimeRead() {
        val recorder = recorder()
        recorder.show(reader, album, 0, 1, 48)
        seconds(30)
        clock.shift -= 3_600_000
        recorder.tick(reader)
        val session = stored.values.single()
        assertEquals(30_000L, session.durationMs)
        assertEquals("never before its start", session.startedAt, session.endedAt)
    }
}
