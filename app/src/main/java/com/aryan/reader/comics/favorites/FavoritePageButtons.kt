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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aryan.reader.shared.ui.InkIcons
import com.aryan.reader.R
import com.aryan.reader.TooltipIconButton
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.pdf.ReaderDocument
import com.aryan.reader.shared.ui.rememberReaderMotionPolicy

@Composable
internal fun rememberFavoritePagesStore(): FavoritePagesStore {
    val context = LocalContext.current
    return remember(context) { FavoritePagesStore.get(context) }
}

/** The reader's star for the page shown. */
@Composable
internal fun FavoritePageButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TooltipIconButton(
        text = stringResource(if (isFavorite) R.string.comics_favorites_remove else R.string.comics_favorites_add),
        description = stringResource(R.string.comics_favorites_button_desc),
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.testTag("FavoritePageButton"),
    ) {
        FavoriteRibbon(
            isFavorite = isFavorite,
            animate = rememberReaderMotionPolicy().animationsEnabled,
            contentDescription = stringResource(if (isFavorite) R.string.comics_favorites_remove else R.string.comics_favorites_add),
            tint = if (isFavorite) MaterialTheme.colorScheme.primary else LocalContentColor.current,
        )
    }
}

/** [FavoritePageButton] wired to the store: all the reader has to give is the page it shows. */
@Composable
internal fun FavoritePageToggle(
    document: ReaderDocument?,
    bookId: String?,
    page: Int,
    book: RecentFileItem?,
    modifier: Modifier = Modifier,
) {
    val store = rememberFavoritePagesStore()
    val pages by store.pages.collectAsStateWithLifecycle()
    val isFavorite = remember(pages, bookId, page) { pages.any { it.page == page && it.bookId == bookId } }
    // Another page's ribbon is another ribbon: turning a page must not play the animation.
    key(bookId, page) {
        FavoritePageButton(
            isFavorite = isFavorite,
            onClick = { if (document != null && bookId != null) store.toggle(document, bookId, page, book) },
            modifier = modifier,
            enabled = document != null && bookId != null,
        )
    }
}

/** Opens the page mosaic. */
@Composable
internal fun MosaicButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TooltipIconButton(
        text = stringResource(R.string.comics_favorites_mosaic),
        description = stringResource(R.string.comics_favorites_mosaic_desc),
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.testTag("PageMosaicButton"),
    ) {
        Icon(InkIcons.Mosaic, contentDescription = stringResource(R.string.comics_favorites_mosaic))
    }
}

/** The ribbon of a kept page: it fills, with a small bounce when [animate]. */
@Composable
internal fun FavoriteRibbon(
    isFavorite: Boolean,
    animate: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val scale = remember { Animatable(1f) }
    val previous = remember { booleanArrayOf(isFavorite) }
    LaunchedEffect(isFavorite, animate) {
        val kept = isFavorite && !previous[0]
        previous[0] = isFavorite
        if (kept && animate) {
            scale.snapTo(0.6f)
            scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
        } else {
            scale.snapTo(1f)
        }
    }
    Icon(
        imageVector = if (isFavorite) InkIcons.Kept else InkIcons.Keep,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
    )
}
