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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.aryan.reader.data.RecentFileItem
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private const val TICK_MS = 20_000L
/** Pages flown over on the way to another one are not read. */
private const val PAGE_SETTLE_MS = 400L

private data class ShownPages(val first: Int, val last: Int, val count: Int)

/** Records the reading of [book] (a book of the library) while [active]; see the other overload. */
@Composable
internal fun ReadingSessionTracker(
    book: RecentFileItem?,
    currentPage: Int,
    pageCount: Int,
    active: Boolean,
    lastVisiblePage: Int = currentPage,
) {
    // Every position save publishes a new item: only what the journal keeps of it matters.
    val described = remember(book) { book?.let(::journalBook) }
    ReadingSessionTracker(described?.bookId, described?.title.orEmpty(), described?.series,
        currentPage, pageCount, active, lastVisiblePage)
}

/**
 * Records the reading time of a book while this is composed, [active] and the app is in front.
 * Pages are 0-based; with several on screen (double page, continuous scroll) [lastVisiblePage] is
 * the last of them. Pass [active] = false while the document loads or restores its position, and
 * in the pane of a split reader that is not in use. Draws nothing.
 */
@Composable
internal fun ReadingSessionTracker(
    bookId: String?,
    title: String,
    series: String?,
    currentPage: Int,
    pageCount: Int,
    active: Boolean,
    lastVisiblePage: Int = currentPage,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val store = remember(context) { ReadingJournalStore.get(context) }
    val shown by rememberUpdatedState(ShownPages(currentPage, lastVisiblePage, pageCount))
    val book by rememberUpdatedState(bookId?.let { JournalBook(it, title, series) })
    val tracking = active && pageCount > 0

    LaunchedEffect(store, lifecycleOwner, bookId, tracking) {
        if (bookId == null || !tracking) return@LaunchedEffect
        store.awaitLoaded()
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val owner = Any()
            try {
                coroutineScope {
                    launch {
                        while (true) {
                            delay(TICK_MS)
                            store.recorder.tick(owner)
                        }
                    }
                    snapshotFlow { shown }.collectLatest { pages ->
                        delay(PAGE_SETTLE_MS)
                        book?.takeIf { it.bookId == bookId }?.let {
                            store.recorder.show(owner, it, pages.first, pages.last, pages.count)
                        }
                    }
                }
            } finally {
                store.recorder.pause(owner)
            }
        }
    }
}
