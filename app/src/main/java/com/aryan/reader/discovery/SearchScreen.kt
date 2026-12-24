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

import com.aryan.reader.shared.ui.ink.LinearProgressIndicator
import com.aryan.reader.shared.ui.whitebear.TextButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.aryan.reader.MainViewModel
import com.aryan.reader.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(mainViewModel: MainViewModel, model: DiscoveryViewModel) {
    val showScanner by model.showScanner.collectAsStateWithLifecycle()
    if (showScanner) {
        BarcodeScanner(onDismiss = { model.showScanner.value = false }, onIsbn = model::scannedIsbn)
    }
    val showWishlist by model.showWishlist.collectAsStateWithLifecycle()
    if (showWishlist) {
        WishlistScreen(model)
        AlbumDetailSheet(model, mainViewModel::onRecentFileClicked)
        return
    }
    val query by model.query.collectAsStateWithLifecycle()
    val local by model.localResults.collectAsStateWithLifecycle()
    val online by model.online.collectAsStateWithLifecycle()
    val remote by model.remoteResults.collectAsStateWithLifecycle()
    val groups by model.searchGroups.collectAsStateWithLifecycle()
    val onlineTab by model.onlineTab.collectAsStateWithLifecycle()
    var editionsOf by remember { mutableStateOf<AlbumGroup?>(null) }
    val openGroup: (AlbumGroup) -> Unit = { group ->
        if (group.editions.size == 1) model.selectAlbum(group.main.album) else editionsOf = group
    }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.nav_search)) }, actions = {
                IconButton(onClick = { model.showWishlist.value = true }) {
                    Icon(Icons.Default.Star, stringResource(R.string.search_wishlist))
                }
            })
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
      BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        // Covers about 150 dp wide: 2 columns on a phone, 5-7 on the tablet.
        val columns = ((maxWidth - 32.dp) / 158.dp).toInt().coerceIn(2, 8)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                OutlinedTextField(query, { model.query.value = it }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.search_hint)) }, singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { model.query.value = "" }) {
                            Icon(Icons.Default.Close, stringResource(R.string.search_clear))
                        }
                    })
            }
            item { TextButton(onClick = { model.showScanner.value = true }) { Text(stringResource(R.string.search_scan)) } }
            item {
                TabRow(selectedTabIndex = if (onlineTab) 1 else 0) {
                    Tab(selected = !onlineTab, onClick = { model.onlineTab.value = false },
                        text = { Text(stringResource(R.string.search_local) + " (${local.size})") })
                    Tab(selected = onlineTab, onClick = { model.onlineTab.value = true },
                        text = { Text(stringResource(R.string.search_bedetheque) + " (${groups.size})") })
                }
            }
            if (!online) item { Text(stringResource(R.string.search_offline), color = MaterialTheme.colorScheme.error) }
            if (!onlineTab && query.isNotBlank() && local.isEmpty()) item { Text(stringResource(R.string.search_no_results)) }
            items(if (onlineTab) emptyList() else local, key = { it.bookId }) { book ->
                Row(Modifier.fillMaxWidth().clickable { mainViewModel.onRecentFileClicked(book) }.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AsyncImage(book.coverImagePath, null, Modifier.size(60.dp, 84.dp), contentScale = ContentScale.Fit)
                    Column(Modifier.weight(1f)) {
                        Text(book.customName ?: book.title ?: book.displayName, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium)
                        Text(listOfNotNull(book.seriesName, book.author).joinToString(" · "), maxLines = 2,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (onlineTab) {
                if (remote.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                if (remote.failed) item {
                    Text(stringResource(R.string.search_failed))
                    TextButton(onClick = model::retrySearch) { Text(stringResource(R.string.search_retry)) }
                }
                if (remote.tooBroad) item { Text(stringResource(R.string.search_too_broad)) }
                if (online && query.isNotBlank() && !remote.loading && !remote.failed && !remote.tooBroad && remote.albums.isEmpty()) {
                    item { Text(stringResource(R.string.search_no_results)) }
                }
                coverGrid(groups.preferred, columns, "main", openGroup)
                if (groups.others.isNotEmpty()) {
                    item(key = "others-header") {
                        Text(stringResource(R.string.search_other_languages, groups.others.size),
                            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                    }
                    coverGrid(groups.others, columns, "others", openGroup)
                }
            }
        }
      }
    }
    editionsOf?.let { group ->
        EditionsSheet(group, onDismiss = { editionsOf = null }) { edition ->
            editionsOf = null
            model.selectAlbum(edition.album)
        }
    }
    AlbumDetailSheet(model, mainViewModel::onRecentFileClicked)
}

/** [groups] as rows of [columns] covers, a LazyColumn item per row. */
private fun androidx.compose.foundation.lazy.LazyListScope.coverGrid(
    groups: List<AlbumGroup>, columns: Int, section: String, onOpen: (AlbumGroup) -> Unit,
) {
    val rows = groups.chunked(columns)
    items(rows.size, key = { "$section-${rows[it].first().key}" }) { index ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            rows[index].forEach { group -> AlbumCoverCard(group, Modifier.weight(1f)) { onOpen(group) } }
            repeat(columns - rows[index].size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/**
 * An album as a cover: "in the library" and "+N editions" marked on it, the tome and title
 * under it, then the publisher.
 */
@Composable
private fun AlbumCoverCard(group: AlbumGroup, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val album = group.main.album
    val extra = group.editions.size - 1
    Column(modifier.clip(MaterialTheme.shapes.small).clickable(role = Role.Button, onClick = onClick).padding(bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(Modifier.fillMaxWidth().aspectRatio(0.72f), shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Box {
                AsyncImage(album.coverUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                if (group.owned != null) CoverBadge(Modifier.align(Alignment.TopStart).padding(6.dp),
                    MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) {
                    Icon(Icons.Default.Check, stringResource(R.string.comic_owned), Modifier.size(14.dp))
                }
                if (extra > 0) CoverBadge(Modifier.align(Alignment.BottomEnd).padding(6.dp),
                    MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer) {
                    Text(pluralStringResource(R.plurals.search_more_editions, extra, extra), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text(listOf(album.tome.removePrefix("#"), album.title).filter(String::isNotBlank).joinToString(" · "),
            style = MaterialTheme.typography.labelLarge, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        Text(listOf(album.series, album.publisher).filter(String::isNotBlank).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CoverBadge(modifier: Modifier, container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color, inner: @Composable () -> Unit) {
    Surface(modifier, color = container, contentColor = content, shape = MaterialTheme.shapes.extraSmall) {
        Box(Modifier.padding(horizontal = 6.dp, vertical = 3.dp)) { inner() }
    }
}

/** The editions of one album (printings, translations), the library's own marked; one opens. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditionsSheet(group: AlbumGroup, onDismiss: () -> Unit, onOpen: (OwnedAlbum) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.search_editions_title, group.editions.size),
            Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            items(group.editions, key = { it.album.bedethequeUrl }) { edition ->
                AlbumRow(edition.album, owned = edition.localBook != null) { onOpen(edition) }
            }
        }
    }
}

@Composable
internal fun AlbumRow(album: ComicAlbum, owned: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AsyncImage(album.coverUrl, null, Modifier.size(80.dp, 112.dp), contentScale = ContentScale.Fit)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(listOf(album.series, album.tome).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.labelLarge)
            Text(album.title, style = MaterialTheme.typography.titleMedium)
            if (owned) OwnershipBadge()
            if (album.authors.isNotBlank()) Text(album.authors, style = MaterialTheme.typography.bodyMedium)
            Text(listOf(album.publisher, album.date).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun OwnershipBadge() {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Default.Check, null, Modifier.size(16.dp))
            Text(stringResource(R.string.comic_owned), style = MaterialTheme.typography.labelMedium)
        }
    }
}
