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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.aryan.reader.shared.ui.ink.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aryan.reader.R
import com.aryan.reader.ThemedBookCover
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.shared.ui.rememberReaderMotionPolicy
import com.aryan.reader.shared.ui.whitebear.AlertDialog
import com.aryan.reader.shared.ui.whitebear.DropdownMenu
import com.aryan.reader.shared.ui.whitebear.DropdownMenuItem
import com.aryan.reader.shared.ui.whitebear.MenuRole
import com.aryan.reader.shared.ui.whitebear.TextButton
import com.aryan.reader.shared.ui.whitebear.WbMenuIcons
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

private val WIDE = 720.dp
private val GAP = 12.dp

private enum class ChartRange(val label: Int) {
    DAYS(R.string.comics_journal_range_days),
    WEEKS(R.string.comics_journal_range_weeks),
    MONTHS(R.string.comics_journal_range_months),
}

/** The reading journal: figures, charts, weekly goal and the sessions recorded so far. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReadingJournalScreen(books: List<RecentFileItem>, onOpenBook: (RecentFileItem) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { ReadingJournalStore.get(context) }
    val goals = remember(context) { ReadingGoalStore.get(context) }
    val sessions by store.sessions.collectAsStateWithLifecycle()
    val loaded by store.loaded.collectAsStateWithLifecycle()
    val goal by goals.goal.collectAsStateWithLifecycle()
    var menu by remember { mutableStateOf(false) }
    var erasing by rememberSaveable { mutableStateOf(false) }
    var settingGoal by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = onBack)

    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.comics_journal_title)) }, navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.comics_journal_back))
            }
        }, actions = {
            if (sessions.isNotEmpty()) Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.content_desc_more_options))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.comics_journal_erase)) },
                        onClick = { menu = false; erasing = true },
                        icon = WbMenuIcons.Delete, role = MenuRole.Delete,
                    )
                }
            }
        })
    }, contentWindowInsets = WindowInsets(0, 0, 0, 0)) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (sessions.isEmpty()) {
                if (loaded) EmptyJournal(Modifier.align(Alignment.Center))
            } else {
                rememberJournalSummary(sessions)?.let { summary ->
                    JournalContent(summary, sessions, books, goal, onEditGoal = { settingGoal = true }, onOpenBook = onOpenBook)
                }
            }
        }
    }

    if (settingGoal) {
        GoalDialog(goal, onSave = { goals.set(it); settingGoal = false }, onDismiss = { settingGoal = false })
    }
    if (erasing) {
        AlertDialog(
            onDismissRequest = { erasing = false },
            title = { Text(stringResource(R.string.comics_journal_erase)) },
            text = { Text(stringResource(R.string.comics_journal_erase_confirm)) },
            confirmButton = {
                TextButton(onClick = { store.clear(); erasing = false }) { Text(stringResource(R.string.comics_journal_erase_action)) }
            },
            dismissButton = { TextButton(onClick = { erasing = false }) { Text(stringResource(R.string.action_cancel)) } },
            destructive = true,
        )
    }
}

@Composable
private fun EmptyJournal(modifier: Modifier) {
    Column(modifier.widthIn(max = 420.dp).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.comics_journal_empty_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(stringResource(R.string.comics_journal_empty_text), style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun JournalContent(
    summary: JournalSummary,
    sessions: List<ReadingSession>,
    books: List<RecentFileItem>,
    goal: ReadingGoal?,
    onEditGoal: () -> Unit,
    onOpenBook: (RecentFileItem) -> Unit,
) {
    val library = remember(books) { books.filter { !it.isDeleted && it.isAvailable }.associateBy { it.bookId } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= WIDE
        val recent = remember(sessions, wide) { sessions.asReversed().chunked(if (wide) 2 else 1) }
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            Modifier.fillMaxSize().testTag("ReadingJournal"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + bottom),
            verticalArrangement = Arrangement.spacedBy(GAP),
        ) {
            item(key = "figures") { Figures(summary, columns = if (wide) 4 else 2) }
            if (wide) {
                item(key = "panels") {
                    Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(GAP)) {
                            ChartPanel(summary)
                            SeriesPanel(summary)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(GAP)) {
                            GoalPanel(goal, summary, onEditGoal)
                            HeatPanel(summary)
                            AveragesPanel(summary)
                        }
                    }
                }
            } else {
                item(key = "chart") { ChartPanel(summary) }
                item(key = "goal") { GoalPanel(goal, summary, onEditGoal) }
                item(key = "heat") { HeatPanel(summary) }
                if (summary.topSeries.isNotEmpty()) item(key = "series") { SeriesPanel(summary) }
                if (summary.msPerPage != null) item(key = "averages") { AveragesPanel(summary) }
            }
            item(key = "recent") {
                Text(stringResource(R.string.comics_journal_recent), Modifier.padding(top = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge)
            }
            items(recent, key = { row -> row.first().id }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    row.forEach { session ->
                        val book = library[session.bookId]
                        SessionRow(session, book, summary.today, Modifier.weight(1f)) { book?.let(onOpenBook) }
                    }
                    if (wide && row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Panel(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        // The border keeps the panels apart where the theme's surfaces are all black.
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

private data class Figure(val title: String, val value: String, val note: String)

@Composable
private fun Figures(summary: JournalSummary, columns: Int) {
    val more = summary.weekMs - summary.previousWeekMs
    val figures = listOf(
        Figure(
            stringResource(R.string.comics_journal_this_week), durationText(summary.weekMs),
            if (summary.previousWeekMs > 0 && more >= 60_000) stringResource(R.string.comics_journal_more_than_last_week, durationText(more))
            else stringResource(R.string.comics_journal_last_week, durationText(summary.previousWeekMs)),
        ),
        Figure(
            stringResource(R.string.comics_journal_streak),
            pluralStringResource(R.plurals.comics_journal_days, summary.streak, summary.streak),
            if (summary.streak > 0 && !summary.readToday) stringResource(R.string.comics_journal_streak_keep)
            else stringResource(R.string.comics_journal_streak_record,
                pluralStringResource(R.plurals.comics_journal_days, summary.longestStreak, summary.longestStreak)),
        ),
        Figure(
            stringResource(R.string.comics_journal_finished_year), summary.finishedThisYear.toString(),
            stringResource(R.string.comics_journal_finished_month, summary.finishedThisMonth),
        ),
        Figure(
            stringResource(R.string.comics_journal_pages), summary.pagesThisYear.toString(),
            stringResource(R.string.comics_journal_this_year),
        ),
    )
    Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
        figures.chunked(columns).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                row.forEach { figure ->
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) {},
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(figure.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(figure.value, style = MaterialTheme.typography.headlineMedium)
                            Text(figure.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChartPanel(summary: JournalSummary) {
    var range by rememberSaveable { mutableStateOf(ChartRange.DAYS) }
    // Counted from the end, so that the current period is the one selected in every range.
    var fromEnd by rememberSaveable { mutableIntStateOf(0) }
    val periods = when (range) {
        ChartRange.DAYS -> summary.days
        ChartRange.WEEKS -> summary.weeks
        ChartRange.MONTHS -> summary.months
    }
    val locale = LocalConfiguration.current.locales[0]
    val label = rememberDateFormatter(when (range) {
        ChartRange.DAYS -> "EEE"
        ChartRange.WEEKS -> "dMMM"
        ChartRange.MONTHS -> "LLL"
    })
    val shortLabel = rememberDateFormatter(when (range) {
        ChartRange.DAYS -> "EEEEE"
        ChartRange.WEEKS -> "dM"
        ChartRange.MONTHS -> "LLLLL"
    })
    val fullLabel = rememberDateFormatter(when (range) {
        ChartRange.DAYS -> "EEEEdMMMM"
        ChartRange.WEEKS -> "dMMMM"
        ChartRange.MONTHS -> "LLLLyyyy"
    })
    val bars = periods.map { period ->
        ChartBar(
            ms = period.ms, label = label.format(period.start), shortLabel = shortLabel.format(period.start),
            value = durationText(period.ms),
            period = if (range == ChartRange.WEEKS) {
                stringResource(R.string.comics_journal_week_span, fullLabel.format(period.start), fullLabel.format(period.end))
            } else {
                fullLabel.format(period.start).asLineStart(locale)
            },
        )
    }
    val selected = (bars.lastIndex - fromEnd).coerceIn(bars.indices)
    Panel(R.string.comics_journal_time) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ChartRange.entries.forEachIndexed { index, entry ->
                SegmentedButton(
                    selected = range == entry, onClick = { range = entry; fromEnd = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = ChartRange.entries.size),
                    icon = {},
                ) { Text(stringResource(entry.label), maxLines = 1) }
            }
        }
        Text(stringResource(R.string.comics_journal_bar_description, bars[selected].period, bars[selected].value),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ReadingBarChart(bars, range, selected, onSelect = { fromEnd = bars.lastIndex - it },
            animate = rememberReaderMotionPolicy().animationsEnabled, modifier = Modifier.fillMaxWidth().height(220.dp))
    }
}

@Composable
private fun GoalPanel(goal: ReadingGoal?, summary: JournalSummary, onEdit: () -> Unit) {
    Panel(R.string.comics_journal_goal_title) { GoalContent(goal, summary, onEdit) }
}

@Composable
private fun HeatPanel(summary: JournalSummary) {
    Panel(R.string.comics_journal_calendar) { ReadingHeatMap(summary.heatMap) }
}

@Composable
private fun SeriesPanel(summary: JournalSummary) {
    val longest = summary.topSeries.firstOrNull()?.ms ?: return
    Panel(R.string.comics_journal_top_series) {
        summary.topSeries.forEach { series ->
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(series.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(durationText(series.ms), style = MaterialTheme.typography.bodyLarge)
                }
                LinearProgressIndicator(progress = { series.ms / longest.coerceAtLeast(1).toFloat() }, modifier = Modifier.fillMaxWidth(),
                    trackColor = MaterialTheme.colorScheme.outlineVariant)
                Text(pluralStringResource(R.plurals.comics_journal_albums, series.albums, series.albums),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AveragesPanel(summary: JournalSummary) {
    val perPage = summary.msPerPage ?: return
    Panel(R.string.comics_journal_averages) {
        summary.averageAlbumMs?.let { Average(R.string.comics_journal_per_album, durationText(it)) }
        val seconds = (perPage / 1000).toInt()
        Average(R.string.comics_journal_per_page,
            if (seconds < 60) stringResource(R.string.comics_journal_seconds, seconds)
            else stringResource(R.string.comics_journal_minutes_seconds, seconds / 60, seconds % 60))
    }
}

@Composable
private fun Average(title: Int, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SessionRow(session: ReadingSession, book: RecentFileItem?, today: LocalDate, modifier: Modifier, onOpen: () -> Unit) {
    val context = LocalContext.current
    val day = rememberDateFormatter("EEEdMMM")
    val dayAndYear = rememberDateFormatter("dMMMyyyy")
    // The library's present names when it still has the book, else those of the time.
    val named = remember(book, session) { book?.let(::journalBook) ?: JournalBook(session.bookId, session.title, session.series) }
    val date = remember(session.startedAt) { Instant.ofEpochMilli(session.startedAt).atZone(ZoneId.systemDefault()).toLocalDate() }
    val time = remember(session.startedAt, context) { DateFormat.getTimeFormat(context).format(Date(session.startedAt)) }
    val dayText = when {
        date == today -> stringResource(R.string.comics_journal_today)
        date == today.minusDays(1) -> stringResource(R.string.comics_journal_yesterday)
        date.year == today.year -> day.format(date)
        else -> dayAndYear.format(date)
    }.asLineStart(LocalConfiguration.current.locales[0])
    Surface(
        onClick = onOpen,
        enabled = book != null,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (book != null) {
                ThemedBookCover(book, Modifier.width(52.dp).aspectRatio(0.74f).clip(MaterialTheme.shapes.extraSmall), contentDescription = null)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(named.series ?: named.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (named.series != null && named.title != named.series) {
                    Text(named.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(stringResource(R.string.comics_journal_day_time, dayText, time), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(durationText(session.durationMs), style = MaterialTheme.typography.titleSmall)
                Text(pluralStringResource(R.plurals.comics_journal_page_count, session.pagesSeen, session.pagesSeen),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (session.finished) {
                    Text(stringResource(R.string.comics_journal_finished), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
