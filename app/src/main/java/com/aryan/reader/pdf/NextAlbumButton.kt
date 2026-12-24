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
package com.aryan.reader.pdf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aryan.reader.R
import com.aryan.reader.shared.ui.ink.InkLineWidth
import com.aryan.reader.shared.ui.ink.inkFrame

/** The comic reader's way to the end-of-album sheet: time spent, rating, following album. */
@Composable
internal fun AlbumFinishedButton(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        AlbumButton(stringResource(R.string.comics_finish_open), Icons.Default.Star, onClick, Modifier.testTag("AlbumFinishedButton"))
    }
}

/** The comic reader's way to the following album of the series. */
@Composable
internal fun NextAlbumButton(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        AlbumButton(stringResource(R.string.reader_next_album), Icons.Default.SkipNext, onClick, Modifier.testTag("NextAlbumButton"))
    }
}

/**
 * The comic reader's "mark as read", for an album read far enough that its remaining pages need not
 * be turned (see [com.aryan.reader.shared.MARK_AS_READ_MIN_PERCENT]).
 */
@Composable
internal fun MarkAsReadButton(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        AlbumButton(stringResource(R.string.reader_mark_as_read), Icons.Default.Check, onClick, Modifier.testTag("MarkAsReadButton"))
    }
}

/** A caption box: paper framed in ink, readable over any page. */
@Composable
private fun AlbumButton(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        border = inkFrame(InkLineWidth),
    ) {
        Row(
            Modifier.heightIn(min = 40.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}
