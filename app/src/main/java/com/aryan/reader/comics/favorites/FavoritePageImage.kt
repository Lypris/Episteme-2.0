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
package com.aryan.reader.comics.favorites

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.aryan.reader.shared.LocalEInkImageColorFilter

/** The saved image of [page], or a star as long as there is none. */
@Composable
internal fun FavoritePageImage(
    store: FavoritePagesStore,
    page: FavoritePage,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val context = LocalContext.current
    // The ratio comes with the image: a new request once it has been saved.
    val request = remember(page.id, page.addedAt, page.aspectRatio) {
        if (page.aspectRatio <= 0f) null
        else ImageRequest.Builder(context).data(store.imageFile(page)).crossfade(true).build()
    }
    var failed by remember(request) { mutableStateOf(request == null) }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (failed) {
            Icon(Icons.Default.Star, contentDescription, Modifier.size(32.dp), tint = LocalContentColor.current.copy(alpha = 0.4f))
        } else {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                onError = { failed = true },
                contentScale = contentScale,
                colorFilter = LocalEInkImageColorFilter.current,
            )
        }
    }
}
