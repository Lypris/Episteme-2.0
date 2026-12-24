/*
 * Episteme Reader - A native Android document reader.
 * Copyright (C) 2026 Episteme
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * mail: epistemereader@gmail.com
 */
package com.aryan.reader.comics.journal

import java.util.BitSet
import java.util.UUID

/** [wall] dates the sessions; [elapsed] measures them, unmoved when the clock is set. */
internal interface JournalClock {
    fun wall(): Long
    fun elapsed(): Long
}

/** Staying longer than this on one page is not counted as reading. */
internal const val MAX_IDLE_MS = 3 * 60_000L
/** A book left and opened again within this time is still the same sitting. */
internal const val SESSION_GAP_MS = 5 * 60_000L
/** The last page ends the album when reached by reading on, not by a jump across it. */
private const val FINISH_REACH = 5

/**
 * Turns page changes and pauses into sessions. One instance serves the whole process, so that a
 * rotation or a reader closed and reopened goes on with the same session. Main thread only.
 *
 * An `owner` is one run of the tracker: only the last one to show a page may count or pause, so a
 * reader that goes away late cannot stop the one that replaced it.
 */
internal class ReadingSessionRecorder(
    private val clock: JournalClock,
    /** The last stored session of a book: the process may have been killed meanwhile. */
    private val recent: (bookId: String) -> ReadingSession?,
    private val save: (ReadingSession) -> Unit,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private class Live(
        val id: String,
        val book: JournalBook,
        val startedAt: Long,
        var endedAt: Long,
        var durationMs: Long,
        val firstPage: Int,
        var lastPage: Int,
        val pages: BitSet,
        var pageCount: Int,
        var finished: Boolean,
    ) {
        fun snapshot() = ReadingSession(id, book.bookId, book.title, book.series, startedAt, endedAt, durationMs,
            firstPage, lastPage, encodePages(pages), pageCount, finished)
    }

    private var live: Live? = null
    private var owner: Any? = null
    /** Up to when the time is counted, and since when the page has not changed ([JournalClock.elapsed]). */
    private var countedTo = 0L
    private var pageSince = 0L
    private var saved: ReadingSession? = null

    /** Pages [first]..[last] (0-based) of [book] are on screen: starts, resumes or goes on with its session. */
    fun show(owner: Any, book: JournalBook, first: Int, last: Int, pageCount: Int) {
        if (pageCount <= 0) return
        val firstPage = first.coerceIn(0, pageCount - 1)
        val lastPage = last.coerceIn(firstPage, pageCount - 1)
        count()
        flush()
        val current = live?.takeIf { it.book.bookId == book.bookId }
        val previous = current?.snapshot() ?: recent(book.bookId)
        val session = if (previous != null && goesOn(previous, firstPage, pageCount)) {
            current ?: resume(previous, book)
        } else {
            val now = clock.wall()
            Live(newId(), book, now, now, 0, firstPage, lastPage, BitSet(), pageCount, finished = false)
        }
        if (lastPage == pageCount - 1 && session.lastPage < lastPage && firstPage - session.lastPage <= FINISH_REACH) {
            session.finished = true
        }
        session.pages.set(firstPage, lastPage + 1)
        session.lastPage = lastPage
        session.pageCount = pageCount
        live = session
        this.owner = owner
        countedTo = clock.elapsed()
        pageSince = countedTo
        flush()
    }

    /** Counts and saves the time so far; to be called regularly while the reader is in front. */
    fun tick(owner: Any) {
        if (owner !== this.owner) return
        count()
        flush()
    }

    /** The reader is no longer in front. */
    fun pause(owner: Any) {
        tick(owner)
        if (owner === this.owner) this.owner = null
    }

    /** Marks the running session of [bookId] finished; false when there is none. */
    fun finish(bookId: String): Boolean {
        val session = live?.takeIf {
            it.book.bookId == bookId && (owner != null || clock.wall() - it.endedAt in 0..SESSION_GAP_MS)
        } ?: return false
        count()
        session.finished = true
        flush()
        return true
    }

    /** Drops the running session, for a journal being erased. */
    fun forget() {
        live = null
        saved = null
    }

    private fun goesOn(session: ReadingSession, firstPage: Int, pageCount: Int): Boolean =
        clock.wall() - session.endedAt in 0..SESSION_GAP_MS &&
            // Finished, then back near the beginning: a new reading.
            !(session.finished && firstPage < pageCount / 2)

    private fun resume(session: ReadingSession, book: JournalBook) = Live(
        session.id, book, session.startedAt, session.endedAt, session.durationMs, session.firstPage,
        session.lastPage, decodePages(session.pageRanges), session.pageCount, session.finished,
    )

    private fun count() {
        val session = live ?: return
        if (owner == null) return
        val now = clock.elapsed()
        val until = minOf(now, pageSince + MAX_IDLE_MS)
        if (until > countedTo) {
            session.durationMs += until - countedTo
            session.endedAt = maxOf(session.startedAt, clock.wall() - (now - until))
            countedTo = until
        }
    }

    private fun flush() {
        val snapshot = live?.snapshot() ?: return
        if (snapshot == saved || !snapshot.isKept) return
        saved = snapshot
        save(snapshot)
    }
}
