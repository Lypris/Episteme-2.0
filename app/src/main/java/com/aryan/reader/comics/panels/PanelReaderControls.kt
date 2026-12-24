package com.aryan.reader.comics.panels

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import com.aryan.reader.shared.ui.InkIcons
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aryan.reader.R
import com.aryan.reader.shared.ui.whitebear.ModalBottomSheet
import com.aryan.reader.shared.ui.whitebear.Switch
import kotlinx.coroutines.delay

private const val CONTROLS_MILLIS = 4000L

/** The bars over the page: where the reading is, the ways out, and the progress in the album. */
@Composable
internal fun PanelReaderControls(
    state: PanelReaderState,
    pageCount: Int,
    held: Boolean,
    onClose: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(state.controlsVisible, state.page, state.stepIndex, state.isOverview, held) {
        if (state.controlsVisible && !held) {
            val shown = accessibility?.calculateRecommendedTimeoutMillis(
                CONTROLS_MILLIS, containsIcons = true, containsText = true, containsControls = true,
            ) ?: CONTROLS_MILLIS
            delay(shown)
            state.controlsVisible = false
        }
    }
    val enter = if (state.animationsEnabled) fadeIn() else EnterTransition.None
    val exit = if (state.animationsEnabled) fadeOut() else ExitTransition.None

    Box(modifier) {
        AnimatedVisibility(state.controlsVisible, Modifier.align(Alignment.TopCenter), enter, exit) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Black.copy(alpha = 0.55f))))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BarButton(Icons.Default.Close, stringResource(R.string.comics_panel_close), onClose)
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(
                        stringResource(R.string.comics_panel_page_of, state.page + 1, pageCount),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    panelStepText(state)?.let {
                        Text(
                            it,
                            color = Color.White.copy(alpha = 0.75f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (state.hasPanels) {
                    val whole = state.isOverview || (state.step?.panelIndex ?: -1) < 0
                    BarButton(
                        icon = if (whole) InkIcons.Panels else InkIcons.WholePage,
                        label = stringResource(if (whole) R.string.comics_panel_back_to_panel else R.string.comics_panel_whole_page),
                        onClick = { state.toggleOverview() },
                    )
                }
                BarButton(Icons.Default.Tune, stringResource(R.string.comics_panel_options), onOptions)
            }
        }
        AnimatedVisibility(state.controlsVisible, Modifier.align(Alignment.BottomCenter), enter, exit) {
            AlbumProgress(
                progress = panelAlbumProgress(state.page, state.stepIndex, state.steps.size, pageCount),
                rightToLeft = state.settings.rightToLeft,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .height(4.dp),
            )
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(icon, contentDescription = label, tint = Color.White)
    }
}

@Composable
private fun AlbumProgress(progress: Float, rightToLeft: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(Color.White.copy(alpha = 0.28f), cornerRadius = round)
        val done = (size.width * progress).coerceAtLeast(size.height)
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(if (rightToLeft) size.width - done else 0f, 0f),
            size = Size(done, size.height),
            cornerRadius = round,
        )
    }
}

/** Shown the first time only; any tap closes it. */
@Composable
internal fun PanelReaderHint(rightToLeft: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = stringResource(R.string.comics_panel_hint_ok),
                onClick = onDismiss,
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .background(Color.Black.copy(alpha = 0.88f), shape)
                .border(1.dp, Color.White.copy(alpha = 0.4f), shape)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.comics_panel_title),
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            // The auto-mirrored arrows follow the app's language; a manga turns them round.
            val turned = Modifier.graphicsLayer { scaleX = if (rightToLeft) -1f else 1f }
            HintLine(
                Icons.AutoMirrored.Filled.ArrowForward,
                stringResource(if (rightToLeft) R.string.comics_panel_hint_next_rtl else R.string.comics_panel_hint_next),
                turned,
            )
            HintLine(
                Icons.AutoMirrored.Filled.ArrowBack,
                stringResource(if (rightToLeft) R.string.comics_panel_hint_previous_rtl else R.string.comics_panel_hint_previous),
                turned,
            )
            HintLine(Icons.Default.Tune, stringResource(R.string.comics_panel_hint_controls))
            HintLine(InkIcons.WholePage, stringResource(R.string.comics_panel_hint_overview))
            Text(
                stringResource(R.string.comics_panel_hint_ok),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}

@Composable
private fun HintLine(icon: ImageVector, text: String, iconModifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = iconModifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(text, color = Color.White, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelReaderOptionsSheet(
    settings: PanelReaderSettings,
    onChange: (PanelReaderSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        scrimColor = Color.Black.copy(alpha = 0.2f),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Text(
                stringResource(R.string.comics_panel_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 8.dp).semantics { heading() },
            )
            SwitchLine(
                stringResource(R.string.comics_panel_whole_page_first),
                stringResource(R.string.comics_panel_whole_page_first_desc),
                settings.wholePageFirst,
            ) { onChange(settings.copy(wholePageFirst = it)) }
            SwitchLine(
                stringResource(R.string.comics_panel_rtl),
                stringResource(R.string.comics_panel_rtl_desc),
                settings.rightToLeft,
            ) { onChange(settings.copy(rightToLeft = it)) }
            ChoiceLine(
                title = stringResource(R.string.comics_panel_dim),
                options = PanelDim.entries,
                selected = settings.dim,
                label = {
                    stringResource(
                        when (it) {
                            PanelDim.OFF -> R.string.comics_panel_dim_off
                            PanelDim.MEDIUM -> R.string.comics_panel_dim_medium
                            PanelDim.STRONG -> R.string.comics_panel_dim_strong
                        }
                    )
                },
            ) { onChange(settings.copy(dim = it)) }
            ChoiceLine(
                title = stringResource(R.string.comics_panel_speed),
                options = PanelSpeed.entries,
                selected = settings.speed,
                label = {
                    stringResource(
                        when (it) {
                            PanelSpeed.SLOW -> R.string.comics_panel_speed_slow
                            PanelSpeed.NORMAL -> R.string.comics_panel_speed_normal
                            PanelSpeed.FAST -> R.string.comics_panel_speed_fast
                            PanelSpeed.INSTANT -> R.string.comics_panel_speed_instant
                        }
                    )
                },
            ) { onChange(settings.copy(speed = it)) }
        }
    }
}

@Composable
private fun SwitchLine(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun <T> ChoiceLine(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                onClick = { onSelect(option) },
                label = { Text(label(option)) },
                leadingIcon = if (option == selected) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
            )
        }
    }
}
