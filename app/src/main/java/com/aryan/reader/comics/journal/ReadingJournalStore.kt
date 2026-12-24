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

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream

/**
 * The reading sessions, one JSON object per line. A session that grows is appended again under the
 * same id and the last line wins; the file is compacted when it is read. Lines that cannot be read
 * are skipped but stay in the file.
 *
 * [dispatcher] must run one task at a time, in order: it is what serialises the file access.
 */
internal class ReadingJournalStore(
    private val file: File,
    dispatcher: CoroutineDispatcher,
    private val clock: JournalClock,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val _sessions = MutableStateFlow<List<ReadingSession>>(emptyList())
    private val _loaded = MutableStateFlow(false)
    /** The last line of the file may be cut: the next one must not be glued to it. */
    private var brokenEnd = false

    /** Oldest first. Empty until [loaded]. */
    val sessions: StateFlow<List<ReadingSession>> = _sessions.asStateFlow()
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    val recorder = ReadingSessionRecorder(clock, recent = { id -> _sessions.value.lastOrNull { it.bookId == id } }, save = ::record)

    init {
        reload()
    }

    /** Reads the file again, e.g. after a backup was restored over it. */
    fun reload() {
        scope.launch {
            _sessions.value = load()
            _loaded.value = true
        }
    }

    suspend fun awaitLoaded() {
        _loaded.first { it }
    }

    /** Adds [session], or replaces the one with its id. A session once finished stays so. */
    fun record(session: ReadingSession) {
        var kept = session
        _sessions.update { list ->
            val index = list.indexOfLast { it.id == session.id }
            if (index < 0) {
                list + session
            } else {
                kept = session.copy(finished = session.finished || list[index].finished)
                list.toMutableList().also { it[index] = kept }
            }
        }
        val line = kept.toLine()
        scope.launch { append(line) }
    }

    /** The user declares the book read: the sitting going on (or just ended) finished it. Main thread. */
    fun markFinished(bookId: String) {
        if (recorder.finish(bookId)) return
        _sessions.value.lastOrNull { it.bookId == bookId && clock.wall() - it.endedAt in 0..SESSION_GAP_MS }
            ?.takeIf { !it.finished }?.let { record(it.copy(finished = true)) }
    }

    /** Erases the whole journal. Main thread. */
    fun clear() {
        recorder.forget()
        _sessions.value = emptyList()
        scope.launch {
            if (file.exists() && !file.delete()) Timber.tag(TAG).w("Journal not erased")
            brokenEnd = false
        }
    }

    private fun load(): List<ReadingSession> {
        brokenEnd = false
        if (!file.exists()) return emptyList()
        val text = try {
            file.readText()
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "Journal unreadable, left as it is")
            brokenEnd = true
            return emptyList()
        }
        val unknown = mutableListOf<String>()
        val byId = LinkedHashMap<String, ReadingSession>()
        var lines = 0
        text.lineSequence().filter(String::isNotBlank).forEach { line ->
            lines++
            val session = ReadingSession.parse(line)
            if (session == null) unknown += line else byId[session.id] = session
        }
        brokenEnd = text.isNotEmpty() && !text.endsWith("\n")
        val sessions = byId.values.sortedBy { it.startedAt }
        if (lines > unknown.size + sessions.size || brokenEnd) {
            try {
                writeAtomically(file, (unknown + sessions.map { it.toLine() }).joinToString("") { it + "\n" })
                brokenEnd = false
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "Journal not compacted")
            }
        }
        return sessions
    }

    private fun append(line: String) {
        try {
            file.parentFile?.mkdirs()
            FileOutputStream(file, true).use { out ->
                out.write(((if (brokenEnd) "\n" else "") + line + "\n").toByteArray())
            }
            brokenEnd = false
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "Session not written")
            brokenEnd = true
        }
    }

    companion object {
        private const val TAG = "ReadingJournal"

        @Volatile private var instance: ReadingJournalStore? = null

        /** The store of the process: sessions are saved from its own scope, whatever screen goes away. */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun get(context: Context): ReadingJournalStore = instance ?: synchronized(this) {
            instance ?: ReadingJournalStore(
                File(context.applicationContext.filesDir, "comics/journal.jsonl"),
                Dispatchers.IO.limitedParallelism(1),
                object : JournalClock {
                    override fun wall() = System.currentTimeMillis()
                    override fun elapsed() = SystemClock.elapsedRealtime()
                },
            ).also { instance = it }
        }
    }
}
