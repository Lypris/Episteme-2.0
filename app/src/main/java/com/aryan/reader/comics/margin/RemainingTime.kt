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

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.aryan.reader.R
import com.aryan.reader.comics.journal.ReadingSession
import kotlin.math.roundToInt

private const val MIN_OWN_PAGES = 5
private const val MIN_PAGES = 15

/** The reader's pace: on this album once enough of it is read, else on every album. */
internal fun readingPaceMs(sessions: List<ReadingSession>, bookId: String?): Long? {
    fun pace(own: List<ReadingSession>, minPages: Int): Long? {
        val pages = own.sumOf { it.pagesSeen }
        return if (pages < minPages) null else own.sumOf { it.durationMs } / pages
    }
    val pace = pace(sessions.filter { it.bookId == bookId }, MIN_OWN_PAGES) ?: pace(sessions, MIN_PAGES)
    // Pages merely leafed through, or left open, say nothing of a pace.
    return pace?.takeIf { it in 3_000L..600_000L }
}

/** A reading time, as roughly as one would say it: 23 minutes are "about twenty". */
internal fun roughMinutes(ms: Long): Int {
    val minutes = (ms / 60_000f).roundToInt()
    return when {
        minutes <= 7 -> minutes.coerceAtLeast(1)
        minutes <= 12 -> 10
        minutes <= 17 -> 15
        minutes <= 25 -> 20
        minutes <= 35 -> 30
        minutes <= 45 -> 40
        minutes <= 55 -> 50
        minutes <= 70 -> 60
        else -> (minutes / 15f).roundToInt() * 15
    }
}

@Composable
private fun roughTimeText(ms: Long): String = when (val minutes = roughMinutes(ms)) {
    10 -> stringResource(R.string.comics_margin_time_10)
    15 -> stringResource(R.string.comics_margin_time_15)
    20 -> stringResource(R.string.comics_margin_time_20)
    30 -> stringResource(R.string.comics_margin_time_30)
    40 -> stringResource(R.string.comics_margin_time_40)
    50 -> stringResource(R.string.comics_margin_time_50)
    60 -> stringResource(R.string.comics_margin_time_60)
    else -> when {
        minutes < 60 -> pluralStringResource(R.plurals.comics_margin_time_minutes, minutes, minutes)
        minutes % 60 == 0 -> pluralStringResource(R.plurals.comics_margin_time_hours, minutes / 60, minutes / 60)
        else -> stringResource(R.string.comics_margin_time_hours_minutes, minutes / 60, minutes % 60)
    }
}

/** "24 more, about twenty minutes"; empty on the last page. */
@Composable
internal fun remainingText(pagesLeft: Int, paceMs: Long?): String = when {
    pagesLeft <= 0 -> ""
    paceMs == null -> stringResource(R.string.comics_margin_left, pagesLeft)
    else -> stringResource(R.string.comics_margin_left_time, pagesLeft, roughTimeText(pagesLeft * paceMs))
}
