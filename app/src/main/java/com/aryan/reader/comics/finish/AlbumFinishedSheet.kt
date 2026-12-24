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
package com.aryan.reader.comics.finish

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aryan.reader.R
import com.aryan.reader.ThemedBookCover
import com.aryan.reader.comics.journal.ReadingJournalStore
import com.aryan.reader.comics.journal.bookReading
import com.aryan.reader.comics.journal.durationText
import com.aryan.reader.dashboardCaption
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.shared.ui.whitebear.ModalBottomSheet
import com.aryan.reader.shared.ui.whitebear.OutlinedButton

private const val COVER_RATIO = 0.74f

/** Material's "star border", absent from the icons the app carries. */
private val EmptyStar: ImageVector by lazy {
    ImageVector.Builder("EmptyStar", 24.dp, 24.dp, 24f, 24f).addPath(
        addPathNodes("M22,9.24l-7.19,-0.62L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21 12,17.27 18.18,21l-1.63,-7.03L22,9.24z" +
            "M12,15.4l-3.76,2.27 1,-4.28 -3.32,-2.88 4.38,-0.38L12,6.1l1.71,4.04 4.38,0.38 -3.32,2.88 1,4.28L12,15.4z"),
        fill = SolidColor(Color.Black),
    ).build()
}

/**
 * Shown when the reader reaches the end of [book]: the time it took, a rating, and what to do next.
 * [next] is the following album of the library; [missingNext] names a volume in between that the
 * library lacks (see [missingFollowing]). None of the actions closes the sheet by itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AlbumFinishedSheet(
    book: RecentFileItem,
    next: RecentFileItem?,
    missingNext: String?,
    isFinished: Boolean,
    onOpenNext: () -> Unit,
    onMarkRead: () -> Unit,
    onRestart: () -> Unit,
    onShowMissing: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val journal = remember(context) { ReadingJournalStore.get(context) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("AlbumFinishedSheet"),
        // Half open, its main action would be below the fold in landscape.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 720.dp,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            val actions: @Composable () -> Unit = {
                Actions(
                    next, missingNext, isFinished, onOpenNext,
                    onMarkRead = {
                        journal.markFinished(book.bookId)
                        onMarkRead()
                    },
                    onRestart, onShowMissing, onDismiss,
                )
            }
            if (maxWidth >= 480.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Cover(book, 168.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Heading(book, journal)
                        Rating(book.bookId)
                        actions()
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(book, 96.dp)
                        Heading(book, journal, Modifier.weight(1f))
                    }
                    Rating(book.bookId)
                    actions()
                }
            }
        }
    }
}

@Composable
private fun Cover(book: RecentFileItem, width: Dp) {
    ThemedBookCover(book, Modifier.width(width).aspectRatio(COVER_RATIO).clip(MaterialTheme.shapes.small), contentDescription = null)
}

@Composable
private fun Heading(book: RecentFileItem, journal: ReadingJournalStore, modifier: Modifier = Modifier) {
    val caption = remember(book) { dashboardCaption(book) }
    val sessions by journal.sessions.collectAsStateWithLifecycle()
    val reading = remember(sessions, book.bookId) { bookReading(sessions, book.bookId) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.comics_finish_title), Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(caption.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (caption.subtitle.isNotEmpty()) {
            Text(caption.subtitle, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (reading.sessions > 0) {
            Text(
                pluralStringResource(R.plurals.comics_finish_time, reading.sessions, durationText(reading.ms), reading.sessions),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun Rating(bookId: String) {
    val context = LocalContext.current
    val store = remember(context) { AlbumRatingsStore.get(context) }
    val ratings by store.ratings.collectAsStateWithLifecycle()
    val stars = ratings[bookId] ?: 0
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.comics_finish_rating), style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row {
            (1..MAX_STARS).forEach { star ->
                Box(
                    // The star already given takes the rating away.
                    Modifier.size(48.dp).clip(CircleShape)
                        .selectable(selected = star == stars, role = Role.RadioButton) { store.rate(bookId, star.takeIf { it != stars }) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (star <= stars) com.aryan.reader.comics.favorites.StarFilledIcon else EmptyStar,
                        contentDescription = pluralStringResource(R.plurals.comics_finish_stars, star, star),
                        modifier = Modifier.size(32.dp),
                        tint = if (star <= stars) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(
    next: RecentFileItem?,
    missingNext: String?,
    isFinished: Boolean,
    onOpenNext: () -> Unit,
    onMarkRead: () -> Unit,
    onRestart: () -> Unit,
    onShowMissing: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (missingNext != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.comics_finish_missing, missingNext), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = onShowMissing) { Text(stringResource(R.string.comics_finish_show_missing)) }
                }
            }
        }
        if (next != null) NextAlbumAction(next, onOpenNext)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!isFinished) OutlinedButton(onClick = onMarkRead) { Text(stringResource(R.string.comics_finish_mark_read)) }
            OutlinedButton(onClick = onRestart) { Text(stringResource(R.string.comics_finish_restart)) }
            OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    }
}

/** The main action, framed like the app's main buttons but tall enough for the next cover. */
@Composable
private fun NextAlbumAction(next: RecentFileItem, onOpen: () -> Unit) {
    val caption = remember(next) { dashboardCaption(next) }
    val name = listOf(caption.title, caption.subtitle).filter(String::isNotBlank).joinToString(" · ")
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.primary,
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().testTag("AlbumFinishedNext"),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(next, 48.dp)
            Text(stringResource(R.string.comics_finish_read_next, name), Modifier.weight(1f), fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.SkipNext, contentDescription = null)
        }
    }
}
