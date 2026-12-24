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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aryan.reader.R

/** The comic reader's way to the end-of-album sheet: time spent, rating, following album. */
@Composable
internal fun AlbumFinishedButton(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        ExtendedFloatingActionButton(
            onClick = onClick,
            containerColor = Color.Black.copy(alpha = 0.75f),
            contentColor = Color.White,
            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            modifier = Modifier.testTag("AlbumFinishedButton")
                .border(1.dp, Color.White.copy(alpha = 0.6f), FloatingActionButtonDefaults.extendedFabShape),
        ) {
            Text(stringResource(R.string.comics_finish_open))
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Default.Star, contentDescription = null)
        }
    }
}

/** The comic reader's way to the following album of the series. */
@Composable
internal fun NextAlbumButton(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        ExtendedFloatingActionButton(
            onClick = onClick,
            containerColor = Color.Black.copy(alpha = 0.75f),
            contentColor = Color.White,
            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            // The border keeps the button visible over the black margins around a page.
            modifier = Modifier.testTag("NextAlbumButton")
                .border(1.dp, Color.White.copy(alpha = 0.6f), FloatingActionButtonDefaults.extendedFabShape),
        ) {
            Text(stringResource(R.string.reader_next_album))
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Default.SkipNext, contentDescription = null)
        }
    }
}

/**
 * The comic reader's "mark as read", for an album read far enough that its remaining pages need not
 * be turned (see [com.aryan.reader.shared.MARK_AS_READ_MIN_PERCENT]).
 */
@Composable
internal fun MarkAsReadButton(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        ExtendedFloatingActionButton(
            onClick = onClick,
            containerColor = Color.Black.copy(alpha = 0.75f),
            contentColor = Color.White,
            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
            modifier = Modifier.testTag("MarkAsReadButton")
                .border(1.dp, Color.White.copy(alpha = 0.6f), FloatingActionButtonDefaults.extendedFabShape),
        ) {
            Text(stringResource(R.string.reader_mark_as_read))
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Default.Check, contentDescription = null)
        }
    }
}
