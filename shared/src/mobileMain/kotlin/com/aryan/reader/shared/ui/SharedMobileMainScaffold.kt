package com.aryan.reader.shared.ui

import com.aryan.reader.shared.ui.ink.inkRing
import com.aryan.reader.shared.ui.ink.inkColor
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * The main-screen shell shared by both phone hosts.
 *
 * Library Beta is the only main destination, so the shell carries no navigation bar and
 * offers no destination switching. It is retained as a single `Scaffold` so both hosts keep
 * identical window-inset behaviour now that the bar is gone.
 */
@Composable
fun SharedMobileMainScaffold(
    modifier: Modifier = Modifier,
    selectedDestination: SharedMobileMainDestination,
    onDestinationSelected: (SharedMobileMainDestination) -> Unit,
    /** The tabs of the bar, in order (fork: the Android app leaves the old Library out). */
    destinations: List<SharedMobileMainDestination> = SharedMobileMainDestination.entries,
    destinationLabel: @Composable (SharedMobileMainDestination) -> Unit = { destination ->
        Text(
            when (destination) {
                SharedMobileMainDestination.HOME -> readerString("nav_home", "Home")
                SharedMobileMainDestination.SEARCH -> readerString("nav_search", "Search")
                SharedMobileMainDestination.LIBRARY -> readerString("nav_library", "Library")
                SharedMobileMainDestination.UNIFIED_LIBRARY -> readerString("nav_unified_library", "Library Beta")
            }
        )
    },
    destinationIcon: @Composable (SharedMobileMainDestination) -> Unit = { destination ->
        val label = when (destination) {
            SharedMobileMainDestination.HOME -> readerString("nav_home", "Home")
            SharedMobileMainDestination.SEARCH -> readerString("nav_search", "Search")
            SharedMobileMainDestination.LIBRARY -> readerString("nav_library", "Library")
            SharedMobileMainDestination.UNIFIED_LIBRARY -> readerString("nav_unified_library", "Library Beta")
        }
        Icon(
            imageVector = when (destination) {
                SharedMobileMainDestination.HOME -> Icons.Default.Home
                SharedMobileMainDestination.SEARCH -> Icons.Default.Search
                SharedMobileMainDestination.LIBRARY -> Icons.AutoMirrored.Filled.LibraryBooks
                SharedMobileMainDestination.UNIFIED_LIBRARY -> Icons.AutoMirrored.Filled.LibraryBooks
            },
            contentDescription = label
        )
    },
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                destinations.forEach { destination ->
                    NavigationBarItem(
                        selected = selectedDestination == destination,
                        onClick = { onDestinationSelected(destination) },
                        // Fork: circled in ink instead of Material's filled pill.
                        icon = { Box(Modifier.inkRing(selectedDestination == destination)) { destinationIcon(destination) } },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color.Transparent,
                            selectedIconColor = inkColor,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        label = { destinationLabel(destination) },
                        modifier = Modifier.testTag(
                            when (destination) {
                                SharedMobileMainDestination.HOME -> "MobileNavHome"
                                SharedMobileMainDestination.SEARCH -> "MobileNavSearch"
                                SharedMobileMainDestination.LIBRARY -> "MobileNavLibrary"
                                SharedMobileMainDestination.UNIFIED_LIBRARY -> "MobileNavUnifiedLibrary"
                            }
                        ),
                    )
                }
            }
        },
        content = content
    )
}
