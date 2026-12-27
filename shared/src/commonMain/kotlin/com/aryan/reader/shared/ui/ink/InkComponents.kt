package com.aryan.reader.shared.ui.ink

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

/*
 * Material's cards and bars, drawn in ink: a pen line around flat paper, no shadow. Like the pills
 * of `whitebear`, a screen gets them by importing these instead of Material's.
 */

@Composable
fun Card(
    modifier: Modifier = Modifier,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    @Suppress("UNUSED_PARAMETER") elevation: CardElevation? = null,
    border: BorderStroke? = inkFrame(InkLineWidth),
    content: @Composable ColumnScope.() -> Unit,
) = androidx.compose.material3.Card(modifier, shape, colors, CardDefaults.cardElevation(0.dp), border, content)

@Composable
fun Card(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors(),
    @Suppress("UNUSED_PARAMETER") elevation: CardElevation? = null,
    border: BorderStroke? = inkFrame(InkLineWidth),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) = androidx.compose.material3.Card(
    onClick, modifier, enabled, shape, colors, CardDefaults.cardElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp, 0.dp), border, interactionSource, content,
)

@Composable
fun ElevatedCard(
    modifier: Modifier = Modifier,
    shape: Shape = CardDefaults.elevatedShape,
    colors: CardColors = CardDefaults.elevatedCardColors(),
    elevation: CardElevation? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Card(modifier, shape, colors, elevation, content = content)

@Composable
fun ElevatedCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CardDefaults.elevatedShape,
    colors: CardColors = CardDefaults.elevatedCardColors(),
    elevation: CardElevation? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Card(onClick, modifier, enabled, shape, colors, elevation, interactionSource = interactionSource, content = content)

@Composable
fun OutlinedCard(
    modifier: Modifier = Modifier,
    shape: Shape = CardDefaults.outlinedShape,
    colors: CardColors = CardDefaults.outlinedCardColors(),
    elevation: CardElevation? = null,
    border: BorderStroke? = inkFrame(InkLineWidth),
    content: @Composable ColumnScope.() -> Unit,
) = Card(modifier, shape, colors, elevation, border, content)

@Composable
fun OutlinedCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CardDefaults.outlinedShape,
    colors: CardColors = CardDefaults.outlinedCardColors(),
    elevation: CardElevation? = null,
    border: BorderStroke? = inkFrame(InkLineWidth),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Card(onClick, modifier, enabled, shape, colors, elevation, border, interactionSource, content)

/** A flat stroke of the accent colour on a grey rule, without Material's gap and stop mark. */
@Composable
fun LinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant,
    strokeCap: StrokeCap = StrokeCap.Round,
    drawStopIndicator: DrawScope.() -> Unit = {},
) = androidx.compose.material3.LinearProgressIndicator(progress, modifier, color, trackColor, strokeCap, 0.dp, drawStopIndicator)

@Composable
fun LinearProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.outlineVariant,
    strokeCap: StrokeCap = StrokeCap.Round,
) = androidx.compose.material3.LinearProgressIndicator(modifier, color, trackColor, strokeCap, 0.dp)

/** A section's title, boxed like the captions of a comic. */
@Composable
fun InkCaption(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    shape: Shape = MaterialTheme.shapes.extraSmall,
) {
    Text(
        text,
        modifier.background(MaterialTheme.colorScheme.primaryContainer, shape).border(inkFrame(InkLineWidth), shape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * The pen line around a picture. On a dark page, where the ink is white, it stays faint: the
 * picture stands out of the black by itself. The picture is cut to the same corners.
 */
@Composable
fun Modifier.inkPicture(shape: Shape = MaterialTheme.shapes.small): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return clip(shape).border(InkLineWidth, if (dark) MaterialTheme.colorScheme.outlineVariant else inkColor, shape)
}

/** The pen circle around the icon of the page one is on. It takes no room of its own. */
@Composable
fun Modifier.inkRing(visible: Boolean): Modifier {
    if (!visible) return this
    val ink = inkColor
    return drawBehind { drawCircle(ink, radius = RING_RADIUS.toPx(), style = Stroke(InkFrameWidth.toPx())) }
}

private val RING_RADIUS = 19.dp
