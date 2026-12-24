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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aryan.reader.R
import com.aryan.reader.shared.ui.whitebear.AlertDialog
import com.aryan.reader.shared.ui.whitebear.OutlinedButton
import com.aryan.reader.shared.ui.whitebear.TextButton
import kotlin.math.roundToInt

private const val MINUTES_STEP = 15
private const val MAX_MINUTES = 40 * 60
private const val MAX_ALBUMS = 50

/** "2 albums sur 3 cette semaine", "1 h 05 sur 3 h 00 cette semaine". */
@Composable
internal fun goalText(goal: ReadingGoal, done: Int): String = when (goal.kind) {
    GoalKind.MINUTES -> stringResource(R.string.comics_journal_goal_time, durationText(done * 60_000L), durationText(goal.target * 60_000L))
    GoalKind.ALBUMS -> pluralStringResource(R.plurals.comics_journal_goal_albums, done, done, goal.target)
}

@Composable
internal fun GoalContent(goal: ReadingGoal?, summary: JournalSummary, onEdit: () -> Unit) {
    if (goal == null) {
        Text(stringResource(R.string.comics_journal_goal_none), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onEdit) { Text(stringResource(R.string.comics_journal_goal_set)) }
        return
    }
    val done = goal.done(summary)
    val part = done / goal.target.toFloat()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { part.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxSize(), strokeWidth = 8.dp,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
            )
            Text(stringResource(R.string.comics_journal_percent, (part * 100).roundToInt()), style = MaterialTheme.typography.titleMedium)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(goalText(goal, done), style = MaterialTheme.typography.bodyLarge)
            if (part >= 1f) {
                Text(stringResource(R.string.comics_journal_goal_reached), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary)
            }
            OutlinedButton(onClick = onEdit) { Text(stringResource(R.string.comics_journal_goal_edit)) }
        }
    }
}

/** Sets the weekly goal; [onSave] with null removes it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoalDialog(goal: ReadingGoal?, onSave: (ReadingGoal?) -> Unit, onDismiss: () -> Unit) {
    var kind by rememberSaveable { mutableStateOf(goal?.kind ?: GoalKind.MINUTES) }
    var minutes by rememberSaveable { mutableIntStateOf(goal?.takeIf { it.kind == GoalKind.MINUTES }?.target ?: 180) }
    var albums by rememberSaveable { mutableIntStateOf(goal?.takeIf { it.kind == GoalKind.ALBUMS }?.target ?: 3) }
    val isMinutes = kind == GoalKind.MINUTES
    fun step(by: Int) {
        if (isMinutes) minutes = (minutes + by * MINUTES_STEP).coerceIn(MINUTES_STEP, MAX_MINUTES)
        else albums = (albums + by).coerceIn(1, MAX_ALBUMS)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.comics_journal_goal_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    GoalKind.entries.forEachIndexed { index, entry ->
                        SegmentedButton(
                            selected = kind == entry, onClick = { kind = entry },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = GoalKind.entries.size),
                        ) {
                            Text(stringResource(
                                if (entry == GoalKind.MINUTES) R.string.comics_journal_goal_kind_time else R.string.comics_journal_goal_kind_albums))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { step(-1) }, enabled = if (isMinutes) minutes > MINUTES_STEP else albums > 1) {
                        Icon(Icons.Default.Remove, stringResource(R.string.comics_journal_goal_less))
                    }
                    Text(
                        if (isMinutes) durationText(minutes * 60_000L) else pluralStringResource(R.plurals.comics_journal_albums, albums, albums),
                        Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.headlineSmall,
                    )
                    IconButton(onClick = { step(1) }, enabled = if (isMinutes) minutes < MAX_MINUTES else albums < MAX_ALBUMS) {
                        Icon(Icons.Default.Add, stringResource(R.string.comics_journal_goal_more))
                    }
                }
                if (goal != null) {
                    TextButton(onClick = { onSave(null) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(R.string.comics_journal_goal_remove))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(ReadingGoal(kind, if (isMinutes) minutes else albums)) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
