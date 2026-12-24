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
package com.aryan.reader.comics.journal

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aryan.reader.R
import java.time.format.TextStyle

/** The bars that are not selected: the same hue, stepped back. */
private const val QUIET_BAR = 0.45f

/** One bar: [value] is its time in words, [period] the full name of its days. */
internal data class ChartBar(val ms: Long, val label: String, val shortLabel: String, val value: String, val period: String)

/** Reading times as bars over a time axis; a tap selects a bar, whose value shows above it. */
@Composable
internal fun ReadingBarChart(
    bars: List<ChartBar>,
    range: Any,
    selected: Int,
    onSelect: (Int) -> Unit,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer(cacheSize = 48)
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val valueStyle = MaterialTheme.typography.labelLarge.copy(color = colors.inverseOnSurface, fontWeight = FontWeight.Bold)
    val axis = remember(bars) { journalAxis(bars.maxOfOrNull { it.ms } ?: 0L) }
    val axisLabels = (0..axis.lines).map { line ->
        val minutes = line * axis.step
        if (axis.step % 60 == 0) stringResource(R.string.comics_journal_axis_hours, minutes / 60)
        else stringResource(R.string.comics_journal_minutes, minutes)
    }
    val gutter = with(density) {
        (axisLabels.maxOf { measurer.measure(it, labelStyle, softWrap = false).size.width }).toDp() + 8.dp
    }
    val growth = remember(range) { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(growth) { growth.animateTo(1f, tween(450)) }

    // Time runs left to right on the canvas: keep the touch areas over their bars.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier) {
            Canvas(Modifier.matchParentSize()) {
                val left = gutter.toPx()
                val slot = (size.width - left) / bars.size
                val texts = bars.map { measurer.measure(it.label, labelStyle, softWrap = false) }
                val labels = if (texts.all { it.size.width <= slot - 2.dp.toPx() }) texts
                    else bars.map { measurer.measure(it.shortLabel, labelStyle, softWrap = false) }
                val bubble = bars.getOrNull(selected)?.let { measurer.measure(it.value, valueStyle, softWrap = false) }
                val bubbleSize = Size((bubble?.size?.width ?: 0) + 16.dp.toPx(), (bubble?.size?.height ?: 0) + 8.dp.toPx())
                val top = bubbleSize.height + 8.dp.toPx()
                val bottom = size.height - labels.maxOf { it.size.height } - 6.dp.toPx()
                val scale = (bottom - top) / axis.max

                axisLabels.forEachIndexed { line, label ->
                    val y = bottom - line * axis.step * scale
                    drawLine(colors.outlineVariant, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
                    val text = measurer.measure(label, labelStyle, softWrap = false)
                    drawText(text, topLeft = Offset(left - 8.dp.toPx() - text.size.width, y - text.size.height / 2f))
                }
                val barWidth = minOf(slot * 0.62f, 40.dp.toPx())
                bars.forEachIndexed { index, bar ->
                    val center = left + slot * (index + 0.5f)
                    val height = (bar.ms / 60_000f * scale * growth.value).coerceAtLeast(if (bar.ms > 0) 2.dp.toPx() else 0f)
                    if (height > 0f) {
                        drawBar(center - barWidth / 2, bottom - height, barWidth, height,
                            colors.primary.copy(alpha = if (index == selected) 1f else QUIET_BAR))
                    }
                    val text = labels[index]
                    drawText(text, color = if (index == selected) colors.onSurface else colors.onSurfaceVariant,
                        topLeft = Offset(center - text.size.width / 2f, size.height - text.size.height))
                }
                if (bubble != null) {
                    val center = left + slot * (selected + 0.5f)
                    val x = (center - bubbleSize.width / 2).coerceIn(0f, (size.width - bubbleSize.width).coerceAtLeast(0f))
                    val barTop = bottom - bars[selected].ms / 60_000f * scale * growth.value
                    val y = (barTop - bubbleSize.height - 6.dp.toPx()).coerceAtLeast(0f)
                    drawRoundRect(colors.inverseSurface, Offset(x, y), bubbleSize, CornerRadius(8.dp.toPx()))
                    drawText(bubble, topLeft = Offset(x + 8.dp.toPx(), y + 4.dp.toPx()))
                }
            }
            Row(Modifier.matchParentSize().padding(start = gutter)) {
                bars.forEachIndexed { index, bar ->
                    val description = stringResource(R.string.comics_journal_bar_description, bar.period, bar.value)
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .selectable(selected = index == selected, interactionSource = remember { MutableInteractionSource() },
                                indication = null, role = Role.RadioButton, onClick = { onSelect(index) })
                            .semantics { contentDescription = description },
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawBar(x: Float, y: Float, width: Float, height: Float, color: Color) {
    val radius = CornerRadius(minOf(4.dp.toPx(), height))
    drawPath(Path().apply {
        addRoundRect(RoundRect(Rect(Offset(x, y), Size(width, height)), topLeft = radius, topRight = radius))
    }, color)
}

/** The last days as bare bars, today in the full colour; its meaning is given by the text beside it. */
@Composable
internal fun MiniBars(days: List<JournalPeriod>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val most = days.maxOfOrNull { it.ms }?.coerceAtLeast(1L) ?: return@Canvas
        val slot = size.width / days.size
        val barWidth = slot * 0.6f
        days.forEachIndexed { index, day ->
            val x = slot * index + (slot - barWidth) / 2
            if (day.ms <= 0) {
                drawRect(colors.outlineVariant, Offset(x, size.height - 2.dp.toPx()), Size(barWidth, 2.dp.toPx()))
            } else {
                val height = (size.height * day.ms / most).coerceAtLeast(3.dp.toPx())
                drawBar(x, size.height - height, barWidth, height,
                    colors.primary.copy(alpha = if (index == days.lastIndex) 1f else QUIET_BAR))
            }
        }
    }
}

private val HEAT_GAP = 3.dp
private val HEAT_GUTTER = 24.dp
private val HEAT_HEADER = 20.dp
private const val HEAT_MIN_WEEKS = 12

/** A calendar of the last weeks, the darker the longer the reading; a tap names the day. */
@Composable
internal fun ReadingHeatMap(weeks: List<List<HeatDay?>>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    val measurer = rememberTextMeasurer(cacheSize = 24)
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val month = rememberDateFormatter("LLL")
    val fullDay = rememberDateFormatter("EEEEdMMMM")
    var picked by remember { mutableStateOf<HeatDay?>(null) }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val count = ((maxWidth - HEAT_GUTTER) / 24.dp).toInt().coerceAtLeast(HEAT_MIN_WEEKS).coerceAtMost(weeks.size)
        val shown = weeks.takeLast(count)
        val pitch: Dp = ((maxWidth - HEAT_GUTTER) / count).coerceAtMost(30.dp)
        val read = shown.sumOf { week -> week.count { it != null && it.ms > 0 } }
        val summary = pluralStringResource(R.plurals.comics_journal_heat_summary, read, read, count)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Canvas(
                Modifier.fillMaxWidth().height(HEAT_HEADER + pitch * 7)
                    .semantics { contentDescription = summary }
                    .pointerInput(shown, pitch) {
                        detectTapGestures { tap ->
                            val column = ((tap.x - HEAT_GUTTER.toPx()) / pitch.toPx()).toInt()
                            val row = ((tap.y - HEAT_HEADER.toPx()) / pitch.toPx()).toInt()
                            val inside = tap.x >= HEAT_GUTTER.toPx() && tap.y >= HEAT_HEADER.toPx()
                            picked = if (inside) shown.getOrNull(column)?.getOrNull(row) else null
                        }
                    },
            ) {
                val step = pitch.toPx()
                val cell = step - HEAT_GAP.toPx()
                var free = 0f
                shown.forEachIndexed { column, week ->
                    val x = HEAT_GUTTER.toPx() + column * step
                    val first = week.first()?.date
                    if (first != null && (column == 0 || shown[column - 1].first()?.date?.month != first.month)) {
                        val text = measurer.measure(month.format(first), labelStyle, softWrap = false)
                        if (x >= free && x + text.size.width <= size.width) {
                            drawText(text, topLeft = Offset(x, 0f))
                            free = x + text.size.width + 4.dp.toPx()
                        }
                    }
                    week.forEachIndexed { row, day ->
                        if (day != null) {
                            drawHeatCell(Offset(x, HEAT_HEADER.toPx() + row * step), cell, heatLevel(day.ms), colors.primary, colors.outlineVariant)
                            if (day == picked) {
                                drawRoundRect(colors.onSurface, Offset(x, HEAT_HEADER.toPx() + row * step), Size(cell, cell),
                                    CornerRadius(3.dp.toPx()), Stroke(2.dp.toPx()))
                            }
                        }
                    }
                }
                shown.firstOrNull()?.forEachIndexed { row, day ->
                    if (day != null && row % 2 == 0) {
                        val text = measurer.measure(day.date.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, locale), labelStyle)
                        drawText(text, topLeft = Offset(0f, HEAT_HEADER.toPx() + row * step + (cell - text.size.height) / 2))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val day = picked
                Text(
                    if (day == null) summary
                    else stringResource(R.string.comics_journal_bar_description, fullDay.format(day.date).asLineStart(locale), durationText(day.ms)),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                )
                Text(stringResource(R.string.comics_journal_heat_less), style = labelStyle)
                (0..4).forEach { level ->
                    Canvas(Modifier.size(12.dp)) { drawHeatCell(Offset.Zero, size.width, level, colors.primary, colors.outlineVariant) }
                }
                Text(stringResource(R.string.comics_journal_heat_more), style = labelStyle)
            }
        }
    }
}

private val HEAT_ALPHA = listOf(0f, 0.3f, 0.5f, 0.75f, 1f)

private fun DrawScope.drawHeatCell(at: Offset, side: Float, level: Int, color: Color, empty: Color) {
    val radius = CornerRadius(3.dp.toPx())
    if (level == 0) {
        val line = 1.dp.toPx()
        drawRoundRect(empty, at + Offset(line / 2, line / 2), Size(side - line, side - line), radius, Stroke(line))
    } else {
        drawRoundRect(color.copy(alpha = HEAT_ALPHA[level]), at, Size(side, side), radius)
    }
}
