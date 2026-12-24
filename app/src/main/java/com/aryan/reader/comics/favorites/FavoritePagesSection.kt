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

import com.aryan.reader.shared.ui.ink.inkPicture
import com.aryan.reader.shared.ui.ink.InkCaption
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aryan.reader.R
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.shared.ui.whitebear.TextButton
import com.aryan.reader.shared.ui.whitebear.WhiteBearWinterFrost

private const val HOME_PAGES = 12

/**
 * The home page's latest favourite pages; nothing at all without any. A page opens its album there,
 * or the gallery when the album has left the library.
 */
@Composable
internal fun FavoritePagesSection(
    onOpenAll: () -> Unit,
    onOpen: (bookId: String, page: Int) -> Unit,
    books: List<RecentFileItem>,
    modifier: Modifier = Modifier,
) {
    val store = rememberFavoritePagesStore()
    val pages by store.pages.collectAsStateWithLifecycle()
    if (pages.isEmpty()) return
    val latest = remember(pages, books) { withCurrentCaptions(pages.take(HOME_PAGES), books) }
    val owned = remember(books) { ownedBookIds(books) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { InkCaption(stringResource(R.string.comics_favorites_title)) }
            TextButton(onClick = onOpenAll) { Text(stringResource(R.string.comics_favorites_see_all)) }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(latest, key = { it.id }) { page ->
                FavoriteTile(store, page) { if (page.bookId in owned) onOpen(page.bookId, page.page) else onOpenAll() }
            }
        }
    }
}

internal fun ownedBookIds(books: List<RecentFileItem>): Set<String> =
    books.filterNot { it.isDeleted }.mapTo(HashSet()) { it.bookId }

@Composable
private fun FavoriteTile(store: FavoritePagesStore, page: FavoritePage, onOpen: () -> Unit) {
    val shape = MaterialTheme.shapes.small
    // The size of the other home page covers.
    Column(Modifier.width(132.dp).clickable(role = Role.Button, onClick = onOpen), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        WhiteBearWinterFrost(page.id.hashCode(), Modifier.fillMaxWidth().aspectRatio(0.74f), shape) {
            FavoritePageImage(
                store, page, contentDescription = null,
                modifier = Modifier.fillMaxSize().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .inkPicture(),
                contentScale = ContentScale.Crop,
            )
        }
        Spacer(Modifier.height(4.dp))
        FavoriteCaption(page)
    }
}

/** The album, then the page. */
@Composable
internal fun FavoriteCaption(page: FavoritePage) {
    val pageLabel = stringResource(R.string.comics_favorites_page, page.page + 1)
    Text(page.title.ifBlank { pageLabel }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
    if (page.subtitle.isNotBlank()) {
        Text(page.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (page.title.isNotBlank()) {
        Text(pageLabel, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
