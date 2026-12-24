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
package com.aryan.reader.comics.margin

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.platform.LocalContext
import com.aryan.reader.comics.panels.PanelPageLoader
import com.aryan.reader.comics.panels.PanelRect
import com.aryan.reader.pdf.OpdsStreamDocumentWrapper
import com.aryan.reader.pdf.ReaderDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.roundToInt

private const val FORMAT = "1"
private const val UNITS = 1000f

/** The panels of the pages, one line each: "12:0,0,500,480;510,0,1000,480". A page may have none. */
internal fun encodeLayouts(pageCount: Int, layouts: Map<Int, List<PanelRect>>): String = buildString {
    append(FORMAT).append(' ').append(pageCount).append('\n')
    layouts.toSortedMap().forEach { (page, panels) ->
        append(page).append(':')
        panels.joinTo(this, ";") { panel ->
            listOf(panel.left, panel.top, panel.right, panel.bottom).joinToString(",") { (it * UNITS).roundToInt().toString() }
        }
        append('\n')
    }
}

/** Empty for a file of another format or of an album whose pages have changed; bad lines are left out. */
internal fun decodeLayouts(text: String, pageCount: Int): Map<Int, List<PanelRect>> {
    val lines = text.lineSequence().iterator()
    if (!lines.hasNext() || lines.next() != "$FORMAT $pageCount") return emptyMap()
    val layouts = HashMap<Int, List<PanelRect>>()
    lines.forEach { line ->
        runCatching {
            val page = line.substringBefore(':').toInt()
            require(page in 0 until pageCount)
            layouts[page] = line.substringAfter(':').split(';').filter { it.isNotEmpty() }.map { panel ->
                val (left, top, right, bottom) = panel.split(',').map { it.toInt() / UNITS }
                PanelRect(left, top, right, bottom).also { require(it.right > it.left && it.bottom > it.top) }
            }
        }
    }
    return layouts
}

/** Keeps the layouts found, in the cache: they can always be found again. */
internal class AlbumLayoutStore @VisibleForTesting constructor(private val directory: File) {
    constructor(context: Context) : this(File(context.cacheDir, "comic_layouts"))

    private fun file(bookId: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(bookId.toByteArray(Charsets.UTF_8))
        return File(directory, digest.take(16).joinToString("") { "%02x".format(it) })
    }

    fun load(bookId: String, pageCount: Int): Map<Int, List<PanelRect>> =
        runCatching { decodeLayouts(file(bookId).readText(), pageCount) }.getOrDefault(emptyMap())

    fun save(bookId: String, pageCount: Int, layouts: Map<Int, List<PanelRect>>) {
        runCatching {
            directory.mkdirs()
            val target = file(bookId)
            val draft = File(directory, target.name + ".tmp")
            draft.writeText(encodeLayouts(pageCount, layouts))
            Files.move(draft.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }.onFailure { Timber.w(it, "Could not keep the layouts of an album") }
    }
}

/** The pages still to look at, those around [from] first. */
internal fun layoutOrder(pageCount: Int, from: Int, known: Set<Int>): List<Int> =
    (0 until pageCount).filterNot { it in known }.sortedBy { abs(it - from) }

/**
 * The panels of every page of the album, for its rail. Found once, in the background, starting
 * around the page read and waiting while [isBusy]; an album read over the network is left alone,
 * as finding them would download it whole.
 */
@Composable
internal fun rememberAlbumLayouts(
    document: ReaderDocument?,
    bookId: String?,
    pageCount: Int,
    page: Int,
    isBusy: () -> Boolean,
): SnapshotStateMap<Int, List<PanelRect>> {
    val context = LocalContext.current.applicationContext
    val layouts = remember(bookId, pageCount) { mutableStateMapOf<Int, List<PanelRect>>() }
    val currentPage by rememberUpdatedState(page)
    val busy by rememberUpdatedState(isBusy)
    LaunchedEffect(document, layouts) {
        if (document == null || bookId == null || pageCount <= 0) return@LaunchedEffect
        val store = AlbumLayoutStore(context)
        layouts.putAll(withContext(Dispatchers.IO) { store.load(bookId, pageCount) })
        if (layouts.size >= pageCount || document is OpdsStreamDocumentWrapper) return@LaunchedEffect
        delay(START_DELAY_MS)
        var unsaved = 0
        suspend fun keep() {
            if (unsaved == 0) return
            unsaved = 0
            val copy = layouts.toMap()
            withContext(NonCancellable + Dispatchers.IO) { store.save(bookId, pageCount, copy) }
        }
        try {
            coroutineScope {
                val loader = PanelPageLoader(document, this, screenPixels = 0)
                for (index in layoutOrder(pageCount, currentPage, layouts.keys.toSet())) {
                    while (busy()) delay(BUSY_DELAY_MS)
                    val found = loader.request(index, rightToLeft = false).await()
                    if (found.bitmap != null) {
                        layouts[index] = loader.panels(found, rightToLeft = false)
                        unsaved++
                    }
                    loader.retainAround(Int.MIN_VALUE / 2)
                    if (unsaved >= SAVE_EVERY) keep()
                    delay(PAUSE_MS)
                }
            }
        } finally {
            keep()
        }
    }
    return layouts
}

private const val START_DELAY_MS = 2_500L
private const val BUSY_DELAY_MS = 250L
private const val PAUSE_MS = 60L
private const val SAVE_EVERY = 12
