package com.aryan.reader.shared.ui.ink

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.aryan.reader.shared.ui.whitebear.LocalWhiteBearItemColors
import com.aryan.reader.shared.ui.whitebear.orElse

/*
 * The app is drawn like a comic page: panels, covers and buttons in a pen line, with soft corners.
 * Screens that take their corners from the theme get these; the others keep the ones they ask for.
 */
val InkShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

/** Strokes of the pen: a panel's frame, and the lighter line of what stands inside one. */
val InkFrameWidth = 2.dp
val InkLineWidth = 1.25.dp

/** The ink: what the chosen theme writes with, or the frame colour the black-yellow theme sets. */
val inkColor: Color
    @Composable get() = LocalWhiteBearItemColors.current.dialogFrame.orElse(MaterialTheme.colorScheme.onSurface)

@Composable
fun inkFrame(width: Dp = InkFrameWidth): BorderStroke = BorderStroke(width, inkColor)
