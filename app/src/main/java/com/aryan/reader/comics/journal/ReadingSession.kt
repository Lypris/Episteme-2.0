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

import com.aryan.reader.COMIC_ARCHIVE_FILE_TYPES
import com.aryan.reader.dashboardCaption
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.discovery.seriesOf
import org.json.JSONObject
import java.util.BitSet

/** What the journal remembers of a book, which may leave the library later. */
internal data class JournalBook(val bookId: String, val title: String, val series: String?)

/** "T3 · Album" with its series for a comic of a series, else the title alone. */
internal fun journalBook(book: RecentFileItem): JournalBook {
    val caption = dashboardCaption(book)
    val series = seriesOf(book)
    return if (book.type in COMIC_ARCHIVE_FILE_TYPES && series != null && caption.title == series && caption.subtitle.isNotBlank()) {
        JournalBook(book.bookId, caption.subtitle, series)
    } else {
        JournalBook(book.bookId, caption.title, series)
    }
}

/**
 * One sitting with a book. [durationMs] is active reading only; [startedAt] and [endedAt] are epoch
 * milliseconds and may be further apart. Pages are 0-based; [pageRanges] lists the ones seen ("0-12,14").
 */
internal data class ReadingSession(
    val id: String,
    val bookId: String,
    val title: String,
    val series: String?,
    val startedAt: Long,
    val endedAt: Long,
    val durationMs: Long,
    val firstPage: Int,
    val lastPage: Int,
    val pageRanges: String,
    val pageCount: Int,
    val finished: Boolean,
    val pagesSeen: Int = decodePages(pageRanges).cardinality(),
) {
    /** A book merely opened is not reading. */
    val isKept: Boolean get() = finished || (durationMs >= MIN_SESSION_MS && pagesSeen >= MIN_SESSION_PAGES)

    fun toLine(): String = JSONObject()
        .put("id", id).put("book", bookId).put("title", title)
        .apply { if (series != null) put("series", series) }
        .put("start", startedAt).put("end", endedAt).put("ms", durationMs)
        .put("first", firstPage).put("last", lastPage).put("pages", pageRanges)
        .put("count", pageCount).put("done", finished)
        .toString()

    companion object {
        /** Null for a line that is not a session (cut short by a crash, edited by hand...). */
        fun parse(line: String): ReadingSession? = runCatching {
            val json = JSONObject(line)
            ReadingSession(
                id = json.getString("id"), bookId = json.getString("book"), title = json.getString("title"),
                series = if (json.has("series")) json.getString("series") else null,
                startedAt = json.getLong("start"), endedAt = json.getLong("end"), durationMs = json.getLong("ms"),
                firstPage = json.getInt("first"), lastPage = json.getInt("last"), pageRanges = json.getString("pages"),
                pageCount = json.getInt("count"), finished = json.getBoolean("done"),
            ).also { require(it.id.isNotBlank() && it.bookId.isNotBlank() && it.startedAt > 0 && it.durationMs >= 0) }
        }.getOrNull()
    }
}

internal const val MIN_SESSION_MS = 20_000L
internal const val MIN_SESSION_PAGES = 2
private const val MAX_PAGE = 1_000_000

internal fun encodePages(pages: BitSet): String = buildString {
    var from = pages.nextSetBit(0)
    while (from >= 0) {
        val to = pages.nextClearBit(from) - 1
        if (isNotEmpty()) append(',')
        append(from)
        if (to > from) append('-').append(to)
        from = pages.nextSetBit(to + 1)
    }
}

internal fun decodePages(text: String): BitSet = BitSet().apply {
    if (text.isBlank()) return@apply
    text.split(',').forEach { range ->
        val from = range.substringBefore('-').toInt()
        val to = range.substringAfter('-').toInt()
        require(from in 0..to && to < MAX_PAGE)
        set(from, to + 1)
    }
}
