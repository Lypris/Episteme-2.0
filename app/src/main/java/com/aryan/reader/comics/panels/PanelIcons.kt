package com.aryan.reader.comics.panels

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal object PanelIcons {
    /** Four panels of a page, one of them lit. */
    val PanelReading: ImageVector by lazy {
        icon("PanelReading") {
            box(3f, 3f, 13f, 11f)
            frame(15f, 3f, 21f, 11f)
            frame(3f, 13f, 9f, 21f)
            frame(11f, 13f, 21f, 21f)
        }
    }

    /** The same page seen whole. */
    val WholePage: ImageVector by lazy {
        icon("WholePage") {
            frame(4f, 2f, 20f, 22f)
            box(7f, 5f, 17f, 11f)
            box(7f, 13f, 11f, 19f)
            box(13f, 13f, 17f, 19f)
        }
    }

    private fun icon(name: String, draw: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd, pathBuilder = draw)
            .build()

    private fun PathBuilder.box(left: Float, top: Float, right: Float, bottom: Float) {
        moveTo(left, top)
        lineTo(right, top)
        lineTo(right, bottom)
        lineTo(left, bottom)
        close()
    }

    private fun PathBuilder.frame(left: Float, top: Float, right: Float, bottom: Float) {
        box(left, top, right, bottom)
        box(left + STROKE, top + STROKE, right - STROKE, bottom - STROKE)
    }

    private const val STROKE = 1.7f
}
