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
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
        FavoriteStar(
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
    // Another page's star is another star: turning a page must not play the animation.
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
        Icon(MosaicIcon, contentDescription = stringResource(R.string.comics_favorites_mosaic))
    }
}

/** An outlined star that fills, with a small bounce when [animate]. */
@Composable
internal fun FavoriteStar(
    isFavorite: Boolean,
    animate: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val scale = remember { Animatable(1f) }
    val previous = remember { booleanArrayOf(isFavorite) }
    LaunchedEffect(isFavorite, animate) {
        val starred = isFavorite && !previous[0]
        previous[0] = isFavorite
        if (starred && animate) {
            scale.snapTo(0.6f)
            scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
        } else {
            scale.snapTo(1f)
        }
    }
    Icon(
        imageVector = if (isFavorite) StarFilledIcon else StarOutlineIcon,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        },
    )
}

// The app's reduced icon set has none of these: its own Star is only an outline.
internal val StarFilledIcon: ImageVector by lazy {
    materialIcon("StarFilled", "M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2L9.19,8.63L2,9.24l5.46,4.73L5.82,21z")
}

internal val StarOutlineIcon: ImageVector by lazy {
    materialIcon(
        "StarOutline",
        "M22,9.24l-7.19,-0.62L12,2L9.19,8.63L2,9.24l5.46,4.73L5.82,21L12,17.27L18.18,21l-1.63,-7.03L22,9.24z" +
            "M12,15.4l-3.76,2.27l1,-4.28l-3.32,-2.88l4.38,-0.38L12,6.1l1.71,4.04l4.38,0.38l-3.32,2.88l1,4.28L12,15.4z",
    )
}

internal val MosaicIcon: ImageVector by lazy {
    materialIcon(
        "GridView",
        "M3,3v8h8V3H3zM9,9H5V5h4V9zM3,13v8h8v-8H3zM9,19H5v-4h4V19zM13,3v8h8V3H13zM19,9h-4V5h4V9z" +
            "M13,13v8h8v-8H13zM19,19h-4v-4h4V19z",
    )
}

private fun materialIcon(name: String, path: String): ImageVector =
    ImageVector.Builder(name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = PathParser().parsePathString(path).toNodes(),
            pathFillType = PathFillType.EvenOdd,
            fill = SolidColor(Color.Black),
        )
        .build()
