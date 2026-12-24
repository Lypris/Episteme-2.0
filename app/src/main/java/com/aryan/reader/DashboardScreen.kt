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
package com.aryan.reader

import com.aryan.reader.shared.ui.ink.LinearProgressIndicator
import com.aryan.reader.shared.ui.whitebear.OutlinedButton
import com.aryan.reader.shared.ui.whitebear.Button
import com.aryan.reader.shared.ui.ink.inkPicture
import com.aryan.reader.shared.ui.ink.inkFrame
import com.aryan.reader.shared.ui.ink.InkLineWidth
import com.aryan.reader.shared.ui.ink.InkCaption
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.shared.ui.whitebear.WhiteBearWinterFrost
import com.aryan.reader.shared.ui.whitebear.WhiteBearWinterScene
import kotlin.math.roundToInt

private val TILE_WIDTH = 132.dp
private const val COVER_RATIO = 0.74f

/**
 * The home page: shortcuts, the book to resume, then the other books in progress, the missing
 * albums, suggestions and the latest additions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    navController: NavHostController,
    discovery: com.aryan.reader.discovery.DiscoveryViewModel,
    onSearch: (String) -> Unit,
) {
    val books by viewModel.dashboard.collectAsStateWithLifecycle()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val sessions by remember(context) { com.aryan.reader.comics.journal.ReadingJournalStore.get(context) }
        .sessions.collectAsStateWithLifecycle()
    val favorites by remember(context) { com.aryan.reader.comics.favorites.FavoritePagesStore.get(context) }
        .pages.collectAsStateWithLifecycle()
    val hasJournal = sessions.isNotEmpty()
    val hasFavorites = favorites.isNotEmpty()
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.nav_home), fontWeight = FontWeight.SemiBold) }, actions = {
                IconButton(onClick = { navController.navigateIfReady(com.aryan.reader.shared.ui.SharedMobileAppDestination.SETTINGS) }) {
                    Icon(Icons.Default.Settings, stringResource(R.string.unified_library_open_settings))
                }
            })
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        WhiteBearWinterScene(state.appWinterThemeEnabled,
            com.aryan.reader.shared.ui.rememberReaderMotionPolicy().reduceMotion, Modifier.fillMaxSize().padding(padding)) {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp),
            contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "shortcuts") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Shortcut(R.string.nav_search, Icons.Default.Search) { onSearch("search") }
                        Shortcut(R.string.search_scan) { onSearch("scan") }
                        Shortcut(R.string.dashboard_sync, Icons.Default.Sync, enabled = !state.isRefreshing) {
                            if (state.syncedFolders.isEmpty()) viewModel.navigateToFolderSync()
                            else viewModel.rescanLibraryForNewBooks()
                        }
                        Shortcut(R.string.search_wishlist, Icons.Default.Star) { onSearch("wishlist") }
                    }
                    if (state.isRefreshing) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                    state.bannerMessage?.let {
                        Text(it.message, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            val resume = books.continuing.firstOrNull()
            if (resume != null) {
                item(key = "resume") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SectionTitle(R.string.dashboard_continue)
                        WhiteBearWinterFrost(0, Modifier.padding(horizontal = 16.dp), MaterialTheme.shapes.large, hero = true) {
                            ResumeCard(resume) { viewModel.onRecentFileClicked(resume) }
                        }
                        val others = books.continuing.drop(1)
                        if (others.isNotEmpty()) CoverRow(others, progress = true, onOpen = viewModel::onRecentFileClicked)
                    }
                }
            }
            if (hasJournal) item(key = "journal") {
                com.aryan.reader.comics.journal.ReadingJournalCard(
                    onOpen = { navController.navigateIfReady(AppDestinations.READING_JOURNAL_SCREEN_ROUTE) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            if (hasFavorites) item(key = "favorites") {
                com.aryan.reader.comics.favorites.FavoritePagesSection(
                    onOpenAll = { navController.navigateIfReady(AppDestinations.FAVORITE_PAGES_SCREEN_ROUTE) },
                    onOpen = viewModel::openComicAtPage,
                    books = state.rawLibraryFiles,
                )
            }
            item(key = "missing") { com.aryan.reader.discovery.LibraryGapsSection(discovery) }
            if (books.suggested.isNotEmpty()) {
                item(key = "suggested") {
                    CoverSection(R.string.dashboard_suggested, books.suggested, viewModel::onRecentFileClicked)
                }
            }
            if (books.added.isNotEmpty()) {
                item(key = "added") {
                    CoverSection(R.string.dashboard_added, books.added, viewModel::onRecentFileClicked)
                }
            } else {
                item(key = "empty") {
                    Text(stringResource(R.string.dashboard_empty), Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        }
    }
    // A missing album's sheet: its details, wishlist, and the series' other volumes.
    com.aryan.reader.discovery.AlbumDetailSheet(discovery, viewModel::onRecentFileClicked)
}

@Composable
private fun Shortcut(label: Int, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    // Outlined: a black theme draws a filled button without any visible container.
    OutlinedButton(onClick = onClick, enabled = enabled,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(stringResource(label))
    }
}

@Composable
private fun SectionTitle(title: Int) {
    InkCaption(stringResource(title), Modifier.padding(horizontal = 16.dp))
}

/** The last book read, large: one tap goes back to it. */
@Composable
private fun ResumeCard(book: RecentFileItem, onOpen: () -> Unit) {
    val caption = remember(book) { dashboardCaption(book) }
    val percent = (book.progressPercentage ?: 0f).coerceIn(0f, 100f)
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        // The big panel of the page.
        border = inkFrame(),
        modifier = Modifier.fillMaxWidth().testTag("DashboardResumeCard"),
    ) {
        Row(Modifier.padding(16.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ThemedBookCover(book, Modifier.width(TILE_WIDTH).aspectRatio(COVER_RATIO).inkPicture())
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(caption.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (caption.subtitle.isNotEmpty()) {
                    Text(caption.subtitle, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.weight(1f),
                        trackColor = MaterialTheme.colorScheme.outlineVariant)
                    Text(stringResource(R.string.dashboard_progress, percent.roundToInt()),
                        style = MaterialTheme.typography.labelMedium)
                }
                Button(onClick = onOpen) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.dashboard_resume))
                }
            }
        }
    }
}

@Composable
private fun CoverSection(title: Int, books: List<RecentFileItem>, onOpen: (RecentFileItem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(title)
        CoverRow(books, progress = false, onOpen = onOpen)
    }
}

@Composable
private fun CoverRow(books: List<RecentFileItem>, progress: Boolean, onOpen: (RecentFileItem) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(books, key = { it.bookId }) { book -> CoverTile(book, progress) { onOpen(book) } }
    }
}

/** A framed cover with its caption, and the progress drawn over the foot of the cover. */
@Composable
private fun CoverTile(book: RecentFileItem, progress: Boolean, onOpen: () -> Unit) {
    val caption = remember(book) { dashboardCaption(book) }
    // Clickable outside the frost and without a clip: the settling snow stands above the cover.
    Column(Modifier.width(TILE_WIDTH).clickable(role = Role.Button, onClick = onOpen),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(COVER_RATIO)) {
            WhiteBearWinterFrost(book.bookId.hashCode(), Modifier.fillMaxSize(), MaterialTheme.shapes.small) {
                ThemedBookCover(book, Modifier.fillMaxSize().inkPicture())
            }
            if (progress) {
                val percent = (book.progressPercentage ?: 0f).coerceIn(0f, 100f)
                // Inside the cover's own corners.
                Column(Modifier.matchParentSize().clip(MaterialTheme.shapes.small), verticalArrangement = Arrangement.Bottom) {
                    Surface(Modifier.align(Alignment.End).padding(end = 5.dp, bottom = 5.dp), color = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.onBackground, border = inkFrame(InkLineWidth),
                        shape = MaterialTheme.shapes.extraSmall) {
                        Text(stringResource(R.string.dashboard_progress, percent.roundToInt()),
                            Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
                    }
                    LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(caption.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        Text(caption.subtitle, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
