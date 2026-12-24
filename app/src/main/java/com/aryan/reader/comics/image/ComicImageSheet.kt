package com.aryan.reader.comics.image

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aryan.reader.R
import com.aryan.reader.TooltipIconButton
import com.aryan.reader.comics.paper.ComicPaperStore
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import com.aryan.reader.shared.ui.whitebear.ModalBottomSheet
import com.aryan.reader.shared.ui.whitebear.TextButton
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The image settings, over the page they change: it stays visible above the sheet and follows the sliders through
 * [rememberComicImageFilter]. Values are saved when a slider is released.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ComicImageSheet(
    bookId: String,
    onDismiss: () -> Unit,
    onAdjustmentsChanged: (ComicImageAdjustments) -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember(context) { ComicImageAdjustmentsStore(context) }
    val defaultAtOpening = remember(store, bookId) { store.default() }
    var forAll by remember(store, bookId) {
        mutableStateOf(store.forBook(bookId) == null && !defaultAtOpening.isNeutral)
    }
    val current = store.effective(bookId)

    fun save(value: ComicImageAdjustments) {
        if (forAll) store.setDefault(value) else store.setForBook(bookId, value)
        onAdjustmentsChanged(value)
    }

    fun preview(value: ComicImageAdjustments) {
        store.preview(bookId.takeUnless { forAll }, value)
        onAdjustmentsChanged(value)
    }

    fun changeScope(all: Boolean) {
        if (all == forAll) return
        val value = store.effective(bookId)
        if (all) {
            store.setDefault(value)
            store.setForBook(bookId, null)
        } else {
            // A change of mind gives the other albums back what they had.
            store.setDefault(defaultAtOpening)
            store.setForBook(bookId, value)
        }
        forAll = all
    }

    // A sheet closed in the middle of a drag keeps what was on screen.
    val saveCurrent by rememberUpdatedState { save(store.effective(bookId)) }
    DisposableEffect(Unit) { onDispose { saveCurrent() } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("ComicImageSheet"),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        scrimColor = Color.Transparent,
    ) {
        val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.5f).dp
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight.coerceAtLeast(200.dp))
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.comics_image_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                TextButton(onClick = { save(ComicImageAdjustments()) }, enabled = !current.isNeutral) {
                    Text(stringResource(R.string.comics_image_reset))
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ComicImagePreset.entries.forEach { preset ->
                    ChoiceChip(presetLabel(preset), current == preset.adjustments) { save(preset.adjustments) }
                }
            }
            AdjustmentSlider(R.string.comics_image_brightness, current.brightness, onChange = {
                preview(store.effective(bookId).copy(brightness = it))
            }, onDone = { saveCurrent() })
            AdjustmentSlider(R.string.comics_image_contrast, current.contrast, onChange = {
                preview(store.effective(bookId).copy(contrast = it))
            }, onDone = { saveCurrent() })
            AdjustmentSlider(R.string.comics_image_saturation, current.saturation, onChange = {
                preview(store.effective(bookId).copy(saturation = it))
            }, onDone = { saveCurrent() })
            AdjustmentSlider(R.string.comics_image_warmth, current.warmth, onChange = {
                preview(store.effective(bookId).copy(warmth = it))
            }, onDone = { saveCurrent() })
            AdjustmentSlider(R.string.comics_image_paper, current.paperCleaning, onChange = {
                preview(store.effective(bookId).copy(paperCleaning = it))
            }, onDone = { saveCurrent() }, range = 0f..1f)

            PaperBackgroundRow()

            Text(
                stringResource(R.string.comics_image_scope),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(stringResource(R.string.comics_image_scope_album), !forAll) { changeScope(false) }
                ChoiceChip(stringResource(R.string.comics_image_scope_all), forAll) { changeScope(true) }
            }
            Text(
                stringResource(if (forAll) R.string.comics_image_scope_all_desc else R.string.comics_image_scope_album_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** For every album at once, whatever the adjustments above apply to. */
@Composable
private fun PaperBackgroundRow() {
    val context = LocalContext.current
    val store = remember(context) { ComicPaperStore(context) }
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = store.enabled, role = Role.Switch) { store.enabled = it }
            .testTag("ComicPaperBackground")
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(stringResource(R.string.comics_paper_background), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.comics_paper_background_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = store.enabled, onCheckedChange = null)
    }
}

@Composable
private fun presetLabel(preset: ComicImagePreset): String = stringResource(
    when (preset) {
        ComicImagePreset.ORIGINAL -> R.string.comics_image_preset_original
        ComicImagePreset.YELLOWED -> R.string.comics_image_preset_yellowed
        ComicImagePreset.VIVID -> R.string.comics_image_preset_vivid
        ComicImagePreset.MONOCHROME -> R.string.comics_image_preset_monochrome
        ComicImagePreset.EVENING -> R.string.comics_image_preset_evening
    }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        leadingIcon = if (selected) {
            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        },
    )
}

@Composable
private fun AdjustmentSlider(
    labelRes: Int,
    value: Float,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    range: ClosedFloatingPointRange<Float> = -1f..1f,
) {
    val label = stringResource(labelRes)
    val percent = (value * 100).roundToInt()
    val shown = if (percent > 0) "+$percent" else percent.toString()
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(104.dp),
        )
        Slider(
            value = value,
            // The neutral position is easy to find again.
            onValueChange = { onChange(if (abs(it) < 0.03f) 0f else it) },
            onValueChangeFinished = onDone,
            valueRange = range,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = shown
                },
        )
        Text(
            shown,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(44.dp),
        )
    }
}

/** The toolbar button that opens [ComicImageSheet]; [active] when the album is drawn with adjustments. */
@Composable
internal fun ComicImageButton(active: Boolean, onClick: () -> Unit) {
    TooltipIconButton(
        active = active,
        text = stringResource(R.string.comics_image_title),
        description = stringResource(R.string.comics_image_tooltip),
        onClick = onClick,
    ) {
        Icon(
            com.aryan.reader.shared.ui.InkIcons.Image,
            contentDescription = stringResource(R.string.comics_image_title),
            tint = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
