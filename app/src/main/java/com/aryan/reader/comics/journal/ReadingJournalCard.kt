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

import com.aryan.reader.shared.ui.ink.inkFrame
import com.aryan.reader.shared.ui.ink.InkCaption
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import com.aryan.reader.shared.ui.ink.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aryan.reader.R

/** The journal on the home page: this week at a glance. Draws nothing until something has been read. */
@Composable
internal fun ReadingJournalCard(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val sessions by remember(context) { ReadingJournalStore.get(context) }.sessions.collectAsStateWithLifecycle()
    val goal by remember(context) { ReadingGoalStore.get(context) }.goal.collectAsStateWithLifecycle()
    if (sessions.isEmpty()) return
    val summary = rememberJournalSummary(sessions) ?: return
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = inkFrame(),
        modifier = modifier.fillMaxWidth().testTag("ReadingJournalCard"),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // The caption hangs from the panel's corner.
            InkCaption(stringResource(R.string.comics_journal_title), Modifier.offset((-16).dp, (-16).dp),
                shape = MaterialTheme.shapes.large.copy(topEnd = CornerSize(0.dp), bottomStart = CornerSize(0.dp)))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(durationText(summary.weekMs), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.comics_journal_this_week), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (summary.streak > 0) {
                    Column(Modifier.weight(1f)) {
                        Text(pluralStringResource(R.plurals.comics_journal_days, summary.streak, summary.streak),
                            style = MaterialTheme.typography.headlineSmall)
                        Text(stringResource(R.string.comics_journal_streak), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                MiniBars(summary.days, Modifier.width(96.dp).height(48.dp))
            }
            goal?.let { goal ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { (goal.done(summary) / goal.target.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(), trackColor = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Text(goalText(goal, goal.done(summary)), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
