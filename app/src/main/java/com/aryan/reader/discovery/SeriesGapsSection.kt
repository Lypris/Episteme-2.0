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
package com.aryan.reader.discovery

import com.aryan.reader.shared.ui.whitebear.TextButton
import com.aryan.reader.shared.ui.ink.InkLineWidth
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.aryan.reader.R

/**
 * The volumes of [series] missing from the library — new releases first — as a row of dimmed
 * covers, each opening its album sheet. A [comic] series is compared with bedetheque.com; any
 * other, or a comic it does not know, can only show the [localGaps] between owned volumes.
 * Shows nothing while bedetheque.com has not answered. [showName] titles it with the series
 * (a folder holding several).
 */
@Composable
internal fun SeriesGapsSection(
    series: String,
    model: DiscoveryViewModel,
    modifier: Modifier = Modifier,
    comic: Boolean = true,
    localGaps: List<Int> = emptyList(),
    showName: Boolean = false,
) {
    if (!comic) {
        if (localGaps.isNotEmpty()) Column(modifier) { SeriesName(series, showName); LocalGapsLine(localGaps) }
        return
    }
    val completion by remember(series, model) { model.seriesCompletion(series) }
        .collectAsStateWithLifecycle(SeriesCompletion.Pending)
    when (val state = completion) {
        SeriesCompletion.Pending -> Unit
        SeriesCompletion.Unknown, SeriesCompletion.Offline ->
            if (localGaps.isNotEmpty()) Column(modifier) { SeriesName(series, showName); LocalGapsLine(localGaps) }
        SeriesCompletion.Failed -> Column(modifier) {
            SeriesName(series, showName)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.series_gaps_failed), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { model.checkSeries(series, retry = true) }) { Text(stringResource(R.string.search_retry)) }
            }
        }
        is SeriesCompletion.Known -> if (state.gaps.gaps.isEmpty()) Column(modifier) {
            SeriesName(series, showName)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.series_complete, state.gaps.owned, state.gaps.total),
                    style = MaterialTheme.typography.bodyMedium)
            }
            if (state.offline) OfflineNote(state.checkedAt)
        } else Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (showName) series else stringResource(R.string.series_gaps_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.comic_series_owned, state.gaps.owned, state.gaps.total),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.offline) OfflineNote(state.checkedAt)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // Stable: within a kind, the series' order.
                items(state.gaps.gaps.sortedBy { it.kind.ordinal }, key = { it.album.bedethequeUrl }) { gap ->
                    GapCard(gap) { model.selectAlbum(gap.album) }
                }
            }
        }
    }
}

@Composable
private fun SeriesName(series: String, show: Boolean) {
    if (show) Text(series, style = MaterialTheme.typography.titleMedium)
}

/** "Missing volumes: 2, 4, 7" from the device's own numbering. */
@Composable
private fun LocalGapsLine(gaps: List<Int>) {
    val numbers = gaps.take(10).joinToString(", ") + if (gaps.size > 10) ", …" else ""
    Text(stringResource(R.string.series_missing_volumes, numbers), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * "Offline — last checked on 12/10/2026": the answer shown is the stored one, and no newer
 * volume can have been found since.
 */
@Composable
internal fun OfflineNote(checkedAt: Long, modifier: Modifier = Modifier) {
    val date = remember(checkedAt) {
        if (checkedAt <= 0) null
        else java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT).format(java.util.Date(checkedAt))
    }
    Text(if (date == null) stringResource(R.string.series_gaps_offline) else stringResource(R.string.series_gaps_offline_since, date),
        modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A missing volume as a dimmed cover; [series] names it where the list mixes series. */
@Composable
internal fun GapCard(gap: SeriesGap, series: String? = null, onClick: () -> Unit) {
    val album = gap.album
    // No clip: the winter theme's settling snow stands above the cover.
    Column(Modifier.width(112.dp)
        .clickable(role = Role.Button, onClick = onClick).padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box {
            // Dimmed: not on the device. The label says so too, for those who can't see the dimming.
            com.aryan.reader.shared.ui.whitebear.WhiteBearWinterFrost(album.title.hashCode(), shape = MaterialTheme.shapes.small) {
                AsyncImage(album.coverUrl, null, Modifier.size(112.dp, 156.dp)
                    // A panel still in blue pencil: its line is the accent's, not the ink's.
                    .clip(MaterialTheme.shapes.small).border(InkLineWidth, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                    .alpha(0.55f),
                    contentScale = ContentScale.Crop)
            }
            GapLabel(gap.kind, Modifier.padding(6.dp))
        }
        if (series != null) Text(series, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(listOf(album.tome, album.title).filter(String::isNotBlank).joinToString(" · "),
            style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (album.date.isNotBlank()) {
            Text(album.date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun GapLabel(kind: GapKind, modifier: Modifier = Modifier) {
    val (text, container, content) = when (kind) {
        GapKind.NEW -> Triple(R.string.series_gap_new, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
        GapKind.UPCOMING -> Triple(R.string.series_gap_upcoming, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.onTertiary)
        GapKind.MISSING -> Triple(R.string.series_gap_missing, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(modifier, color = container, contentColor = content, shape = MaterialTheme.shapes.extraSmall) {
        Text(stringResource(text), Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
    }
}
