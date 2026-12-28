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

import com.aryan.reader.shared.ui.ink.InkCaption
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aryan.reader.R

/**
 * The home page's "Missing albums": every volume missing from the comic series the library
 * collects, by release date with the upcoming ones first, each opening its album sheet.
 * Nothing at all for a library without comic series; while unchecked series are looked up, a
 * line says how far it got.
 */
@Composable
fun LibraryGapsSection(model: DiscoveryViewModel, modifier: Modifier = Modifier) {
    val state by model.libraryGaps.collectAsStateWithLifecycle()
    if (state.total == 0) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        InkCaption(stringResource(R.string.dashboard_missing), Modifier.padding(horizontal = 16.dp))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (state.seriesWithGaps > 0) {
                val albums = pluralStringResource(R.plurals.dashboard_missing_albums, state.count, state.count)
                val series = pluralStringResource(R.plurals.dashboard_missing_series, state.seriesWithGaps, state.seriesWithGaps)
                Text(stringResource(R.string.dashboard_missing_summary, albums, series),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                state.offline -> OfflineNote(state.oldestCheck)
                state.scanning -> Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.dashboard_missing_scanning, state.checked, state.total),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (state.gaps.isEmpty()) {
            if (state.checked > 0 && !state.scanning) Text(stringResource(R.string.dashboard_missing_none),
                Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // No item keys: the row then holds its place by index, so volumes found by the scan
            // while it is shown join the list without scrolling it away from its start.
            items(state.gaps) { entry ->
                GapCard(entry.gap, series = entry.series) { model.selectAlbum(entry.gap.album) }
            }
        }
    }
}
