package com.aryan.reader.shared.ui.whitebear

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import com.aryan.reader.shared.ui.SharedUiTokens
import com.aryan.reader.shared.ui.SharedWinterFrosted
import com.aryan.reader.shared.ui.SharedWinterHomeContainer
import com.aryan.reader.shared.ui.sharedWinterCardFrostIntensity
import com.aryan.reader.shared.ui.sharedWinterHeroFrostIntensity

/**
 * Upstream's winter theme for the fork's own screens. Upstream only decorates its own home, which
 * the fork replaces, so the switch had nothing to act on; these open it to the app module.
 */
@Composable
fun WhiteBearWinterScene(
    enabled: Boolean,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SharedWinterHomeContainer(
        enabled = enabled,
        modifier = modifier,
        reduceMotion = reduceMotion,
        content = content,
    )
}

/** Frost and settling snow on a cover or card; a plain box outside a [WhiteBearWinterScene]. */
@Composable
fun WhiteBearWinterFrost(
    seed: Int,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(SharedUiTokens.cardRadius),
    hero: Boolean = false,
    content: @Composable () -> Unit,
) {
    SharedWinterFrosted(
        baseIntensity = if (hero) sharedWinterHeroFrostIntensity() else sharedWinterCardFrostIntensity(),
        seed = seed,
        modifier = modifier,
        shape = shape,
        forceHeroCorners = hero,
        content = content,
    )
}
