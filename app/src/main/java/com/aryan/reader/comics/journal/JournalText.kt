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

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.aryan.reader.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** "1 h 05", "42 min", "< 1 min". */
@Composable
internal fun durationText(ms: Long): String {
    val minutes = (ms / 60_000).toInt()
    return when {
        minutes >= 60 -> stringResource(R.string.comics_journal_hours_minutes, minutes / 60, minutes % 60)
        minutes > 0 || ms <= 0 -> stringResource(R.string.comics_journal_minutes, minutes)
        else -> stringResource(R.string.comics_journal_under_a_minute)
    }
}

/** A formatter for the date fields of [skeleton] in the order [locale] writes them. */
internal fun dateFormatter(skeleton: String, locale: Locale): DateTimeFormatter =
    runCatching { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale) }
        .getOrElse { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }

@Composable
internal fun rememberDateFormatter(skeleton: String): DateTimeFormatter {
    val locale = LocalConfiguration.current.locales[0]
    return remember(skeleton, locale) { dateFormatter(skeleton, locale) }
}

/** For a date that starts a line: "Mardi 24 décembre". */
internal fun String.asLineStart(locale: Locale): String = replaceFirstChar { it.titlecase(locale) }

/** The last figures computed: a list item coming back into view shows them at once. Main thread only. */
private var lastSummary: Pair<List<ReadingSession>, JournalSummary>? = null

/** The figures of [sessions], null until computed; brought up to date when the screen comes back another day. */
@Composable
internal fun rememberJournalSummary(sessions: List<ReadingSession>): JournalSummary? {
    val locale = LocalConfiguration.current.locales[0]
    var now by remember { mutableStateOf(Instant.now()) }
    LifecycleResumeEffect(Unit) {
        now = Instant.now()
        onPauseOrDispose { }
    }
    var summary by remember { mutableStateOf(lastSummary?.takeIf { it.first === sessions }?.second) }
    LaunchedEffect(sessions, now, locale) {
        val computed = withContext(Dispatchers.Default) {
            journalSummary(sessions, ZoneId.systemDefault(), now, firstDayOfWeek(locale))
        }
        lastSummary = sessions to computed
        summary = computed
    }
    return summary
}
