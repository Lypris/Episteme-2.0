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

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aryan.reader.R
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.shared.AndroidShareArtifactManager
import com.aryan.reader.shared.ui.rememberReaderMotionPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.coroutines.cancellation.CancellationException

/** Every favourite page of the library, by series if wanted; a tap shows it full screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavoritePagesScreen(
    books: List<RecentFileItem>,
    onOpen: (bookId: String, page: Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = rememberFavoritePagesStore()
    val pages by store.pages.collectAsStateWithLifecycle()
    val loaded by store.loaded.collectAsStateWithLifecycle()
    LaunchedEffect(books, loaded) { if (loaded) store.refreshCaptions(books) }

    val owned = remember(books) { ownedBookIds(books) }
    val groups = remember(pages) { favoriteGroups(pages) }
    var wantedGroup by rememberSaveable { mutableStateOf<String?>(null) }
    // The last page of a series may just have been removed.
    val group = wantedGroup?.takeIf { wanted -> groups.any { it.name == wanted } }
    val shown = remember(pages, group) { if (group == null) pages else pages.filter { it.group == group } }
    var viewedId by rememberSaveable { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val removedMessage = stringResource(R.string.comics_favorites_removed)
    val undoLabel = stringResource(R.string.comics_favorites_undo)
    val shareFailed = stringResource(R.string.comics_favorites_share_failed)

    fun remove(page: FavoritePage) {
        if (shown.size <= 1) viewedId = null
        store.remove(page)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(removedMessage, undoLabel, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) store.restore(page) else store.discardImage(page)
        }
    }

    BackHandler(onBack = onBack)
    Box(modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(stringResource(R.string.comics_favorites_title), maxLines = 1)
                            if (pages.isNotEmpty()) {
                                Text(pluralStringResource(R.plurals.comics_favorites_count, shown.size, shown.size), maxLines = 1,
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.comics_favorites_back))
                        }
                    },
                )
            },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (groups.size > 1) GroupChips(groups, group, total = pages.size) { wantedGroup = it }
                if (pages.isNotEmpty()) Gallery(store, shown) { viewedId = it.id }
                else if (loaded) EmptyGallery()
            }
        }
        if (viewedId != null && shown.isNotEmpty()) {
            FavoritePageViewer(
                store = store,
                pages = shown,
                initialId = viewedId.orEmpty(),
                isOwned = { it.bookId in owned },
                onOpen = { onOpen(it.bookId, it.page) },
                onShare = { page ->
                    scope.launch { if (!shareFavoritePage(context, store, page)) snackbar.showSnackbar(shareFailed) }
                },
                onRemove = ::remove,
                onDismiss = { viewedId = null },
            )
        }
        SnackbarHost(
            snackbar,
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing)
                // Above the viewer's buttons.
                .padding(bottom = if (viewedId != null) 72.dp else 0.dp),
        )
    }
}

@Composable
private fun GroupChips(groups: List<FavoriteGroup>, selected: String?, total: Int, onSelect: (String?) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected == null, { onSelect(null) }, { Text(stringResource(R.string.comics_favorites_all, total)) })
        groups.forEach { group ->
            FilterChip(
                selected = group.name == selected,
                onClick = { onSelect(if (group.name == selected) null else group.name) },
                label = { Text(stringResource(R.string.comics_favorites_group, group.name, group.count)) },
            )
        }
    }
}

@Composable
private fun Gallery(store: FavoritePagesStore, pages: List<FavoritePage>, onView: (FavoritePage) -> Unit) {
    val animate = rememberReaderMotionPolicy().animationsEnabled
    val shape = MaterialTheme.shapes.medium
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(150.dp),
        state = rememberLazyStaggeredGridState(),
        modifier = Modifier.fillMaxSize().testTag("FavoritePagesGallery"),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = 8.dp,
            bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
        ),
        verticalItemSpacing = 16.dp,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(pages, key = { it.id }) { page ->
            Column(
                (if (animate) Modifier.animateItem() else Modifier).fillMaxWidth()
                    .clickable(role = Role.Button) { onView(page) },
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                FavoritePageImage(
                    store, page, contentDescription = null,
                    modifier = Modifier.fillMaxWidth()
                        .aspectRatio(page.aspectRatio.takeIf { it > 0f }?.coerceIn(0.4f, 2.5f) ?: 0.72f)
                        .clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
                )
                Spacer(Modifier.height(4.dp))
                FavoriteCaption(page)
            }
        }
    }
}

/** Says how to star a page. */
@Composable
private fun EmptyGallery() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(com.aryan.reader.shared.ui.InkIcons.Keep, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.comics_favorites_empty_title), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(stringResource(R.string.comics_favorites_empty_text), Modifier.widthIn(max = 420.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** False when the image could not be handed to another app. */
private suspend fun shareFavoritePage(context: Context, store: FavoritePagesStore, page: FavoritePage): Boolean = try {
    val artifact = withContext(Dispatchers.IO) {
        AndroidShareArtifactManager.create(
            context = context,
            requestedFileName = favoriteShareName(page),
            write = { output -> store.imageFile(page).inputStream().use { it.copyTo(output) } },
        )
    }
    context.startActivity(Intent.createChooser(AndroidShareArtifactManager.buildShareIntent(artifact, "image/jpeg"), null))
    true
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Timber.w(e, "Favourite page not shared")
    false
}
