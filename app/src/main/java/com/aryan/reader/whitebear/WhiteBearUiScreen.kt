package com.aryan.reader.whitebear

import com.aryan.reader.shared.ui.whitebear.Button
import com.aryan.reader.shared.ui.whitebear.OutlinedButton
import com.aryan.reader.shared.ui.whitebear.TextButton
import com.aryan.reader.shared.ui.whitebear.Switch
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.vector.ImageVector
import com.aryan.reader.shared.ui.whitebear.MenuRole
import com.aryan.reader.shared.ui.whitebear.WbMenuIcons
import com.aryan.reader.shared.ui.whitebear.color
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.text.font.Font
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.aryan.reader.AppFontPreference
import com.aryan.reader.AppFontPreferenceKind
import com.aryan.reader.CustomTopAppBar
import com.aryan.reader.MainViewModel
import com.aryan.reader.R
import com.aryan.reader.data.CustomFontEntity
import com.aryan.reader.rememberFilePickerLauncher
import com.aryan.reader.supportedFontMimeTypes
import java.io.File
import kotlin.math.roundToInt

/** Indent per hierarchy level — deep on purpose, so orientation is instantaneous. */
private val IndentStep = 32.dp

@Composable
fun WhiteBearUiScreen(
    viewModel: MainViewModel,
    onBackClick: () -> Unit,
    onOpenAppSettings: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val state = remember { WhiteBearUiState.get(context) }
    val gestureState = remember { WhiteBearGestureState.get(context) }
    val libraryState = remember { WhiteBearLibraryState.get(context) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val customFonts by viewModel.customFonts.collectAsStateWithLifecycle()

    var pickerSlot by remember { mutableStateOf<WhiteBearSlot?>(null) }
    var pickerOriginal by remember { mutableIntStateOf(0) }
    var showResetDialog by remember { mutableStateOf(false) }

    // Export/Import: the export directory is queried for the latest export when the page
    // opens, and again whenever the panel closes (a fresh export changes the answer).
    var showExim by remember { mutableStateOf(false) }
    var eximStatus by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    LaunchedEffect(showExim) {
        if (!showExim) {
            eximStatus = withContext(Dispatchers.IO) { WhiteBearExport.lastExportStatus(context) }
        }
    }

    // 保存復元 automation (contract v2): a sister app may trigger this app's export headlessly
    // and back its data up, gated by the switch below. The token is an extra 白い熊 may ask
    // for — off by default, because a pasted secret cannot survive the wipe this exists to
    // recover from. All three rows live in the Export/Import section, because that is where
    // 白い熊 looks for anything to do with backups.
    var automationOn by remember { mutableStateOf(WhiteBearAutomation.isEnabled(context)) }
    var automationRequireToken by remember {
        mutableStateOf(WhiteBearAutomation.requiresToken(context))
    }
    var automationToken by remember { mutableStateOf(WhiteBearAutomation.token(context)) }
    var allFilesAccess by remember { mutableStateOf(hasAllFilesAccess()) }
    var showRegenerateTokenDialog by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        allFilesAccess = hasAllFilesAccess()
        onPauseOrDispose { }
    }

    Scaffold(
        topBar = {
            CustomTopAppBar(
                title = { Text(stringResource(R.string.fork_set_ui_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        contentWindowInsets = WindowInsets.navigationBars
    ) { padding ->
        // The page is a folding accordion: every section is folded by default and remembers
        // whether it is open; the chip index on top jumps to a section (tap) and reorders the
        // sections (long-press drag). Order and fold state live in the UI prefs, so they travel
        // with an export.
        val sections = mutableListOf<WbSection>()
        sections += WbSection("exim", stringResource(R.string.fork_set_export_import)) {
            EximEntryRow(status = eximStatus) { showExim = true }
            AutomationSwitchRow(
                checked = automationOn,
                onToggle = { value ->
                    automationOn = value
                    WhiteBearAutomation.setEnabled(context, value)
                }
            )
            if (automationOn) {
                AutomationTokenSwitchRow(
                    checked = automationRequireToken,
                    onToggle = { value ->
                        automationRequireToken = value
                        WhiteBearAutomation.setRequiresToken(context, value)
                        if (value) automationToken = WhiteBearAutomation.token(context)
                    }
                )
            }
            // Hidden while the token is not being asked for: a 48-character secret sitting
            // under an off switch invites 白い熊 to paste it somewhere it will do nothing.
            if (automationOn && automationRequireToken) {
                AutomationTokenRow(
                    token = automationToken,
                    onCopy = {
                        clipboard.setText(AnnotatedString(automationToken))
                        Toast.makeText(context, context.getString(R.string.fork_set_automation_token_copied), Toast.LENGTH_SHORT).show()
                    },
                    onRegenerate = { showRegenerateTokenDialog = true }
                )
            }
            if (automationOn && !allFilesAccess) {
                PillActionRow(
                    label = stringResource(R.string.fork_set_grant_all_files_short),
                    icon = WbMenuIcons.Security,
                    role = MenuRole.Connect,
                    level = 1,
                    opens = true,
                    summary = stringResource(R.string.fork_set_grant_all_files_summary),
                    onClick = { openAllFilesAccessSettings(context) }
                )
            }
        }
        sections += WbSection("general", stringResource(R.string.fork_set_section_general)) {
            SwitchRow(
                label = stringResource(R.string.fork_set_use_ui),
                icon = WbMenuIcons.Sparkle,
                role = MenuRole.View,
                checked = state.enabled,
                level = 1,
                onToggle = { state.updateEnabled(it) }
            )
            PillActionRow(
                label = stringResource(R.string.fork_set_reset_everything),
                icon = WbMenuIcons.Delete,
                role = MenuRole.Delete,
                level = 1,
                opens = false,
                summary = stringResource(R.string.fork_set_reset_everything_summary),
                onClick = { showResetDialog = true }
            )
        }
        sections += WbSection("colors", stringResource(R.string.fork_set_section_colors)) {
            SubHeader(stringResource(R.string.fork_set_colors_foundation), level = 1)
            listOf(
                WhiteBearSlot.BACKGROUND,
                WhiteBearSlot.TEXT,
                WhiteBearSlot.ACCENT,
                WhiteBearSlot.BORDER
            ).forEach { slot ->
                ColorRow(slot = slot, argb = state.color(slot), level = 2) {
                    pickerOriginal = state.color(slot)
                    pickerSlot = slot
                }
            }
            SubHeader(stringResource(R.string.fork_set_colors_surfaces), level = 1)
            listOf(WhiteBearSlot.SURFACE, WhiteBearSlot.SURFACE_HIGH).forEach { slot ->
                ColorRow(slot = slot, argb = state.color(slot), level = 2) {
                    pickerOriginal = state.color(slot)
                    pickerSlot = slot
                }
            }
            SubHeader(stringResource(R.string.fork_set_colors_notes_switches), level = 1)
            listOf(WhiteBearSlot.NOTE, WhiteBearSlot.SWITCH_OFF).forEach { slot ->
                ColorRow(slot = slot, argb = state.color(slot), level = 2) {
                    pickerOriginal = state.color(slot)
                    pickerSlot = slot
                }
            }
            SubHeader(stringResource(R.string.fork_set_colors_menu_icons), level = 1)
            listOf(
                WhiteBearSlot.MENU_CONNECT,
                WhiteBearSlot.MENU_MARK,
                WhiteBearSlot.MENU_CONTACT,
                WhiteBearSlot.MENU_SHARE,
                WhiteBearSlot.MENU_BLOCK,
                WhiteBearSlot.MENU_DELETE
            ).forEach { slot ->
                ColorRow(slot = slot, argb = state.color(slot), level = 2) {
                    pickerOriginal = state.color(slot)
                    pickerSlot = slot
                }
            }
            WhiteBearColorsPreview(state)
        }
        sections += WbSection("typography", stringResource(R.string.desktop_typography)) {
            SubHeader(stringResource(R.string.fork_set_typography_font), level = 1)
            FontChoices(
                current = uiState.appFontPreference.sanitized(),
                customFonts = customFonts,
                level = 2,
                onSelect = viewModel::setAppFontPreference
            )
            AddFontRow(level = 2, viewModel = viewModel)
            SubHeader(stringResource(R.string.fork_set_typography_size_weight), level = 1)
            SliderRow(
                label = stringResource(R.string.fork_set_text_size),
                value = state.fontScale,
                valueText = String.format("×%.2f", state.fontScale),
                range = 0.8f..1.4f,
                steps = 11,
                level = 2,
                onChange = { state.updateFontScale(it) }
            )
            SliderRow(
                label = stringResource(R.string.fork_set_text_weight),
                value = state.fontWeight.toFloat(),
                valueText = if (state.fontWeight == 0) stringResource(R.string.label_default) else state.fontWeight.toString(),
                range = 0f..900f,
                steps = 8,
                level = 2,
                onChange = { state.updateFontWeight((it / 100f).roundToInt() * 100) }
            )
            WhiteBearTypographyPreview(state)
        }
        sections += WbSection("shape", stringResource(R.string.fork_set_section_shape)) {
            SliderRow(
                label = stringResource(R.string.fork_set_corner_roundness),
                value = state.cornerRadius,
                valueText = "${state.cornerRadius.roundToInt()} dp",
                range = 0f..28f,
                steps = 27,
                level = 1,
                onChange = { state.updateCornerRadius(it.roundToInt().toFloat()) }
            )
            SliderRow(
                label = stringResource(R.string.fork_set_border_thickness),
                value = state.borderWidth,
                valueText = String.format("%.1f dp", state.borderWidth),
                range = 0f..6f,
                steps = 11,
                level = 1,
                onChange = { state.updateBorderWidth((it * 2).roundToInt() / 2f) }
            )
            WhiteBearShapePreview(state)
        }
        sections += WbSection("library", stringResource(R.string.fork_set_section_library_view)) {
            SwitchRow(
                label = stringResource(R.string.fork_set_grid_layout),
                icon = WbMenuIcons.Tools,
                role = MenuRole.View,
                checked = libraryState.gridLayout,
                level = 1,
                onToggle = { libraryState.updateGridLayout(it) }
            )
            SliderRow(
                label = stringResource(R.string.fork_set_thumbnail_height),
                value = libraryState.thumbnailHeight,
                valueText = "${libraryState.thumbnailHeight.toInt()} dp",
                range = 100f..320f,
                steps = 21,
                level = 1,
                onChange = { libraryState.updateThumbnailHeight(it) }
            )
            SliderRow(
                label = stringResource(R.string.fork_set_title_size),
                value = libraryState.titleFontSize,
                valueText = "${libraryState.titleFontSize.toInt()} sp",
                range = 9f..24f,
                steps = 14,
                level = 1,
                onChange = { libraryState.updateTitleFontSize(it) }
            )
            SliderRow(
                label = stringResource(R.string.fork_set_author_size),
                value = libraryState.authorFontSize,
                valueText = "${libraryState.authorFontSize.toInt()} sp",
                range = 8f..20f,
                steps = 11,
                level = 1,
                onChange = { libraryState.updateAuthorFontSize(it) }
            )
        }
        sections += WbSection("gestures", stringResource(R.string.fork_set_section_gestures)) {
            SwitchRow(
                label = stringResource(R.string.fork_set_gestures_enable),
                icon = WbMenuIcons.Touch,
                role = MenuRole.View,
                checked = gestureState.enabled,
                level = 1,
                onToggle = { gestureState.updateEnabled(it) }
            )
            GestureHelpText(stringResource(R.string.fork_set_gestures_help), level = 1)
            SubHeader(stringResource(R.string.fork_set_page_turning), level = 1)
            SwitchRow(
                label = stringResource(R.string.fork_set_tap_to_turn_pages),
                icon = WbMenuIcons.PageTurn,
                role = MenuRole.View,
                checked = gestureState.tapToTurnPages,
                level = 2,
                onToggle = { gestureState.updateTapToTurnPages(it) }
            )
            SliderRow(
                label = stringResource(R.string.fork_set_page_turn_amount),
                value = gestureState.pageTurnStepPercent.toFloat(),
                valueText = "${gestureState.pageTurnStepPercent}%",
                range = 70f..100f,
                steps = 5,
                level = 2,
                onChange = { gestureState.updatePageTurnStepPercent((it / 5f).roundToInt() * 5) }
            )
            PageTurnSoundChooser(
                selected = gestureState.pageTurnSound,
                level = 2,
                onSelect = { choice ->
                    gestureState.updatePageTurnSound(choice)
                    if (choice in 1..WhiteBearSound.SOUND_COUNT) {
                        WhiteBearSound.get(context).play(choice)
                    }
                }
            )
            PageTurnAnimationChooser(
                selected = gestureState.pageTurnAnimation,
                level = 2,
                onSelect = { gestureState.updatePageTurnAnimation(it) }
            )
            SliderRow(
                label = stringResource(R.string.fork_set_animation_speed),
                value = gestureState.pageTurnAnimMs.toFloat(),
                valueText = "${gestureState.pageTurnAnimMs} ms",
                range = 150f..1500f,
                steps = 26,
                level = 2,
                onChange = { gestureState.updatePageTurnAnimMs((it / 50f).roundToInt() * 50) }
            )
            Row(modifier = Modifier.padding(start = IndentStep * 2, top = 6.dp, bottom = 4.dp)) {
                WhiteBearPageTurnPreview(
                    style = gestureState.pageTurnAnimation,
                    durationMs = gestureState.pageTurnAnimMs
                )
            }
            GestureHelpText(
                stringResource(R.string.fork_set_page_turn_animation_help),
                level = 2
            )
            SubHeader(stringResource(R.string.fork_set_vertical_swipes), level = 1)
            SwitchRow(
                label = stringResource(R.string.fork_set_right_swipe_font_size),
                icon = WbMenuIcons.Text,
                role = MenuRole.View,
                checked = gestureState.rightSwipeFontSize,
                level = 2,
                onToggle = { gestureState.updateRightSwipeFontSize(it) }
            )
            SwitchRow(
                label = stringResource(R.string.fork_set_left_swipe_brightness),
                icon = WbMenuIcons.Brightness,
                role = MenuRole.View,
                checked = gestureState.leftSwipeBrightness,
                level = 2,
                onToggle = { gestureState.updateLeftSwipeBrightness(it) }
            )
        }
        sections += WbSection("split", stringResource(R.string.fork_set_section_split_reading)) {
            SliderRow(
                label = stringResource(R.string.fork_set_companion_font_scale),
                value = gestureState.companionFontScale,
                valueText = String.format("×%.2f", gestureState.companionFontScale),
                range = 0.5f..3.0f,
                steps = 24,
                level = 1,
                onChange = { gestureState.updateCompanionFontScale(it) }
            )
        }
        sections += WbSection("writing", stringResource(R.string.fork_set_section_writing)) {
            var rubySpace by remember { mutableStateOf(WhiteBearWritingMode.loadRubySpace(context)) }
            SwitchRow(
                label = stringResource(R.string.fork_set_ruby_spacing),
                icon = WbMenuIcons.LineSpacing,
                role = MenuRole.View,
                checked = rubySpace,
                level = 1,
                onToggle = {
                    rubySpace = it
                    WhiteBearWritingMode.saveRubySpace(context, it)
                }
            )
            GestureHelpText(
                stringResource(R.string.fork_set_writing_direction_help),
                level = 1
            )
        }
        sections += WbSection("maintenance", stringResource(R.string.fork_set_section_maintenance)) {
            PillActionRow(
                label = stringResource(R.string.fork_set_reset_section_order),
                icon = WbMenuIcons.Refresh,
                role = MenuRole.View,
                level = 1,
                opens = false,
                summary = stringResource(R.string.fork_set_reset_section_order_summary),
                onClick = { state.resetSectionOrder() }
            )
        }
        val scrollState = rememberScrollState()
        val scope = rememberCoroutineScope()
        val headerTops = remember { mutableStateMapOf<String, Float>() }
        val byId = sections.associateBy { it.id }
        val ordered = state.sectionOrder.mapNotNull { byId[it] } + sections.filter { it.id !in state.sectionOrder }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            // The link to the app's own settings: the first, thick pill under the page title.
            Spacer(Modifier.height(6.dp))
            PillActionRow(
                label = stringResource(R.string.fork_set_app_settings),
                icon = Icons.Default.Settings,
                role = MenuRole.View,
                level = 0,
                main = true,
                opens = true,
                summary = stringResource(R.string.fork_set_app_settings_summary),
                onClick = onOpenAppSettings
            )
            SectionIndex(
                sections = ordered,
                onJump = { id ->
                    state.setSectionOpen(id, true)
                    scope.launch {
                        // Two frames, so the rows just unfolded are measured and can be scrolled to.
                        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                        headerTops[id]?.let { top -> scrollState.animateScrollTo(top.roundToInt()) }
                    }
                },
                onReorder = { state.updateSectionOrder(it) }
            )
            ordered.forEachIndexed { index, section ->
                key(section.id) {
                    val open = section.id in state.openSections
                    SectionHeader(
                        text = section.title,
                        first = index == 0,
                        open = open,
                        modifier = Modifier.onGloballyPositioned { headerTops[section.id] = it.positionInParent().y },
                        onToggle = { state.setSectionOpen(section.id, !open) }
                    )
                    if (open) section.content(this@Column)
                }
            }
        }
    }

    if (showExim) {
        WhiteBearExportImportSheet(
            onDismiss = { showExim = false },
            onFinished = {
                showExim = false
                onBackClick()
            }
        )
    }

    pickerSlot?.let { slot ->
        WhiteBearColorPickerDialog(
            title = whiteBearSlotLabel(slot),
            initialArgb = pickerOriginal,
            defaultArgb = slot.defaultArgb,
            recentColors = state.recentColors,
            onPreview = { state.setColor(slot, it, persist = false) },
            onConfirm = { argb ->
                state.setColor(slot, argb)
                state.addRecentColor(argb)
                pickerSlot = null
            },
            onCancel = {
                state.setColor(slot, pickerOriginal, persist = false)
                pickerSlot = null
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(R.string.fork_set_reset_dialog_title)) },
            text = { Text(stringResource(R.string.fork_set_reset_dialog_text)) },
            confirmButton = {
                Button(onClick = {
                    state.resetAll()
                    showResetDialog = false
                }) { Text(stringResource(R.string.action_reset)) }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showRegenerateTokenDialog) {
        AlertDialog(
            onDismissRequest = { showRegenerateTokenDialog = false },
            title = { Text(stringResource(R.string.fork_set_regenerate_token_title)) },
            text = {
                Text(stringResource(R.string.fork_set_regenerate_token_text))
            },
            confirmButton = {
                Button(onClick = {
                    automationToken = WhiteBearAutomation.regenerate(context)
                    showRegenerateTokenDialog = false
                    Toast.makeText(context, context.getString(R.string.fork_set_automation_token_generated), Toast.LENGTH_SHORT).show()
                }) { Text(stringResource(R.string.ai_regenerate)) }
            },
            dismissButton = {
                TextButton(onClick = { showRegenerateTokenDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

// `hasAllFilesAccess` and `openAllFilesAccessSettings` live in WhiteBearAllFilesGate.kt — the
// startup gate and this settings row must never disagree about what「granted」means or about
// which Settings page actually opens on EMUI, and two copies of that is how they would.

/**
 * The 保存復元 master switch — nothing in the automation contract answers until this is on.
 *
 * **Default ON** since contract v2: a phone that has just been wiped has nothing configured on
 * it, so an app that ships closed cannot be restored. It stays a switch rather than going away
 * because closing one app off has to remain possible, and a feature that can be turned on but
 * never off is one 白い熊 cannot retreat from.
 */
@Composable
private fun AutomationSwitchRow(checked: Boolean, onToggle: (Boolean) -> Unit) {
    ExplainedRow(
        label = stringResource(R.string.fork_set_automation_export),
        description = stringResource(R.string.fork_set_automation_export_desc),
        level = 1,
        onClick = { onToggle(!checked) }
    ) { Switch(checked = checked, onCheckedChange = onToggle) }
}

/**
 * 「Use authorization token?」 — **default OFF**.
 *
 * Off means any sister app may drive the automation; on means a caller must also present the
 * token below. Either way the data door checks the caller's package name, its uid and its
 * signing certificate, which is what actually keeps a stranger out — see
 * `automation/AutomationCallers`.
 */
@Composable
private fun AutomationTokenSwitchRow(checked: Boolean, onToggle: (Boolean) -> Unit) {
    ExplainedRow(
        label = stringResource(R.string.fork_set_use_authorization_token),
        description = stringResource(R.string.fork_set_use_authorization_token_desc),
        level = 1,
        onClick = { onToggle(!checked) }
    ) { Switch(checked = checked, onCheckedChange = onToggle) }
}

/** Tap copies the whole token; Regenerate replaces it. */
@Composable
private fun AutomationTokenRow(token: String, onCopy: () -> Unit, onRegenerate: () -> Unit) {
    ExplainedRow(
        label = stringResource(R.string.fork_set_automation_token),
        description = stringResource(R.string.fork_set_automation_token_tap),
        tag = WhiteBearAutomation.abbreviated(token),
        level = 1,
        onClick = onCopy
    ) { OutlinedButton(onClick = onRegenerate) { Text(stringResource(R.string.ai_regenerate)) } }
}

/**
 * A settings item that carries an explanation (black-yellow-theme skill): bold accent label,
 * an optional bold-monospace tag line, the description in dim gold, and a thin dim-gold rule
 * down the item's left edge. The control sits on the right; the row is only as tall as its
 * content.
 */
@Composable
private fun ExplainedRow(
    label: String,
    description: String,
    level: Int,
    onClick: () -> Unit,
    tag: String? = null,
    control: @Composable () -> Unit
) {
    val note = whiteBearNoteColor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = IndentStep * level, top = 2.dp, bottom = 2.dp)
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(note)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (tag != null) {
                Text(
                    tag,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(description, fontSize = 13.sp, lineHeight = 17.sp, color = note)
        }
        Spacer(Modifier.width(10.dp))
        control()
    }
}

/** Live sample of text, icons, borders, corners and buttons — restyles as settings change. */
@Composable
private fun WhiteBearPreviewBox(
    state: WhiteBearUiState,
    level: Int = 1,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val borderWidth = state.borderWidth.dp
    var boxModifier = Modifier
        .fillMaxWidth()
        .padding(start = IndentStep * level, top = 8.dp)
        .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium)
    if (state.borderWidth > 0f) {
        boxModifier = boxModifier.border(
            borderWidth, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.medium
        )
    }
    Column(modifier = boxModifier.padding(12.dp), content = content)
}

@Composable
private fun WhiteBearColorsPreview(state: WhiteBearUiState) {
    WhiteBearPreviewBox(state) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.Settings,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Icon(
                painterResource(id = R.drawable.palette),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.fork_set_preview_text_on_background),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(onClick = {}) { Text(stringResource(R.string.fork_set_preview_main)) }
            OutlinedButton(onClick = {}) { Text(stringResource(R.string.fork_set_preview_regular)) }
            var sampleOn by remember { mutableStateOf(true) }
            Switch(checked = sampleOn, onCheckedChange = { sampleOn = it })
            Switch(checked = !sampleOn, onCheckedChange = { sampleOn = !it })
        }
    }
}

@Composable
private fun WhiteBearTypographyPreview(state: WhiteBearUiState) {
    WhiteBearPreviewBox(state) {
        Text(
            "白い熊 書籍閲覧 — AaBb 012 あ亜",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            stringResource(R.string.fork_set_preview_secondary_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun WhiteBearShapePreview(state: WhiteBearUiState) {
    WhiteBearPreviewBox(state) {
        Text(
            stringResource(
                R.string.fork_set_preview_corner_border,
                state.cornerRadius.roundToInt(),
                state.borderWidth
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (state.borderWidth > 0f) {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 6.dp),
                thickness = state.borderWidth.dp,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

/**
 * kxkb-style section header: a thin full-width hairline separating it from the previous
 * section (omitted on the first), then a 20 sp bold accent title with a 2 dp underline
 * exactly as wide as the text.
 */
@Composable
private fun SectionHeader(
    text: String,
    first: Boolean = false,
    open: Boolean = true,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit = {}
) {
    Column(modifier.fillMaxWidth()) {
        // The line above a section stays whether the section is folded or open.
        if (!first) {
            HorizontalDivider(
                modifier = Modifier.padding(top = if (open) 20.dp else 6.dp),
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.35f)
            )
        }
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.width(IntrinsicSize.Max).padding(top = if (open) 16.dp else 8.dp, bottom = 6.dp)) {
                Text(
                    text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                if (open) "⌄" else "›",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

/** One foldable section of the page: a stable id (persisted), its heading, its rows. */
private class WbSection(
    val id: String,
    val title: String,
    val content: @Composable ColumnScope.() -> Unit
)

/**
 * The jump index: a wrapping grid of small outlined chips, one per section. A tap unfolds the
 * section and scrolls to it; a long-press lifts the chip into a drag, and the chips reorder
 * live under the finger — the sections below follow, and the order is saved on drop.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionIndex(
    sections: List<WbSection>,
    onJump: (String) -> Unit,
    onReorder: (List<String>) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val ids = sections.map { it.id }
    val titles = remember(ids) { sections.associate { it.id to it.title } }
    var order by remember(ids) { mutableStateOf(ids) }
    val latestOrder by rememberUpdatedState(order)
    val latestOnReorder by rememberUpdatedState(onReorder)
    val bounds = remember { mutableStateMapOf<String, Rect>() }
    var dragging by remember { mutableStateOf<String?>(null) }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        order.forEach { id ->
            key(id) {
                val lifted = dragging == id
                val shape = RoundedCornerShape(percent = 50)
                Text(
                    titles[id].orEmpty(),
                    fontSize = 13.sp,
                    fontWeight = if (lifted) FontWeight.Bold else FontWeight.Normal,
                    color = accent,
                    maxLines = 1,
                    modifier = Modifier
                        .onGloballyPositioned { bounds[id] = Rect(it.positionInParent(), it.size.toSize()) }
                        .clip(shape)
                        .border(if (lifted) 3.dp else 1.25.dp, accent, shape)
                        .pointerInput(id) { detectTapGestures(onTap = { onJump(id) }) }
                        .pointerInput(id) {
                            var finger = Offset.Zero
                            detectDragGesturesAfterLongPress(
                                onDragStart = { start ->
                                    dragging = id
                                    finger = (bounds[id]?.topLeft ?: Offset.Zero) + start
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    finger += amount
                                    val over = bounds.entries.firstOrNull { it.key != id && it.value.contains(finger) }?.key
                                    if (over != null) {
                                        val current = latestOrder
                                        val to = current.indexOf(over)
                                        if (to >= 0) {
                                            order = current.toMutableList().apply {
                                                remove(id)
                                                add(to.coerceIn(0, size), id)
                                            }
                                        }
                                    }
                                },
                                onDragEnd = {
                                    dragging = null
                                    latestOnReorder(latestOrder)
                                },
                                onDragCancel = {
                                    dragging = null
                                    latestOnReorder(latestOrder)
                                }
                            )
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

/** kxkb-style subgroup header: 16 sp medium accent title, 1.5 dp text-wide underline. */
@Composable
private fun SubHeader(text: String, level: Int) {
    Column(
        Modifier
            .padding(start = IndentStep * level, top = 10.dp, bottom = 2.dp)
            .width(IntrinsicSize.Max)
    ) {
        Text(
            text,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.5.dp)
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}

/**
 * The Export/Import entry row under the page's first heading — title, description, and
 * the last-export line for the persisted export directory (red when unset or empty).
 */
@Composable
private fun EximEntryRow(status: Pair<String, Boolean>?, onClick: () -> Unit) {
    PillActionRow(
        label = stringResource(R.string.fork_set_export_import_open),
        icon = WbMenuIcons.Save,
        role = MenuRole.Share,
        level = 1,
        main = true,
        opens = true,
        summary = stringResource(R.string.fork_set_export_import_entry_desc),
        onClick = onClick
    ) {
        status?.let { (message, warn) ->
            Text(
                message,
                fontSize = 13.sp,
                color = if (warn) Color(0xFFFF5252) else whiteBearNoteColor(),
                modifier = Modifier.padding(start = PillTextInset, top = 3.dp)
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PageTurnSoundChooser(selected: Int, level: Int, onSelect: (Int) -> Unit) {
    Column(modifier = Modifier.padding(start = IndentStep * level, top = 4.dp, bottom = 2.dp)) {
        Text(
            stringResource(R.string.fork_set_page_turn_sound),
            style = MaterialTheme.typography.bodyMedium
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val labels = listOf(0 to stringResource(R.string.fork_set_page_turn_sound_off), 1 to "1", 2 to "2", 3 to "3", 4 to "4", 5 to "5")
            labels.forEach { (value, label) ->
                androidx.compose.material3.FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text(label) }
                )
            }
        }
    }
}

@Composable
private fun PageTurnAnimationChooser(
    selected: WhiteBearPageTurnAnimation,
    level: Int,
    onSelect: (WhiteBearPageTurnAnimation) -> Unit
) {
    Column(modifier = Modifier.padding(start = IndentStep * level, top = 4.dp, bottom = 2.dp)) {
        Text(
            stringResource(R.string.fork_set_page_turn_animation),
            style = MaterialTheme.typography.bodyMedium
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            WhiteBearPageTurnAnimation.entries.forEach { style ->
                androidx.compose.material3.FilterChip(
                    selected = selected == style,
                    onClick = { onSelect(style) },
                    label = { Text(pageTurnAnimationLabel(style)) }
                )
            }
        }
    }
}

@Composable
private fun GestureHelpText(text: String, level: Int) {
    Text(
        text,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        color = whiteBearNoteColor(),
        modifier = Modifier.padding(start = IndentStep * level, top = 2.dp, bottom = 2.dp)
    )
}

@Composable
private fun ColorRow(slot: WhiteBearSlot, argb: Int, level: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = IndentStep * level, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            whiteBearSlotLabel(slot),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium
        )
        ColorSwatchBox(argb = argb, size = 26.dp)
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    level: Int,
    icon: ImageVector? = null,
    role: MenuRole = MenuRole.View,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
            .padding(start = IndentStep * level, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = role.color())
            Spacer(Modifier.width(10.dp))
        }
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}

/** Horizontal inset of a pill's label; its explanation beneath is aligned to it. */
private val PillTextInset = 18.dp

/**
 * A row that does something when tapped (black-yellow-theme skill, “every pressable row is a
 * pill”, 白い熊 2026-11-07): an outlined pill as wide as its label, never filled — 3 dp frame and bold
 * label for the main action of its section, 1.25 dp otherwise — with › when it opens
 * something, and its explanation beneath in dim gold. Only the pill is the touch target.
 */
@Composable
private fun PillActionRow(
    label: String,
    level: Int,
    opens: Boolean,
    onClick: () -> Unit,
    main: Boolean = false,
    summary: String? = null,
    icon: ImageVector? = null,
    role: MenuRole = MenuRole.View,
    below: @Composable () -> Unit = {}
) {
    // A destructive row lends its red to frame and label; any other row only colours its icon.
    val ink = if (role == MenuRole.Delete) role.color() else MaterialTheme.colorScheme.primary
    val iconInset = if (icon != null) 30.dp else 0.dp
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = IndentStep * level, top = 3.dp, bottom = 3.dp)
    ) {
        // The pill hugs its label — never stretched across the line.
        Row(
            modifier = Modifier
                .clip(shape)
                .border(if (main) 3.dp else 1.25.dp, ink, shape)
                .clickable(onClick = onClick)
                .padding(start = PillTextInset, end = 16.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = role.color())
                Spacer(Modifier.width(10.dp))
            }
            Text(
                label,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (main) FontWeight.Bold else FontWeight.Normal,
                color = ink
            )
            if (opens) {
                Text(
                    "\u203A",
                    fontSize = 22.sp,
                    fontWeight = if (main) FontWeight.Bold else FontWeight.Normal,
                    color = ink,
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
        }
        if (!summary.isNullOrEmpty()) {
            Text(
                summary,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                color = whiteBearNoteColor(),
                modifier = Modifier.padding(start = PillTextInset + iconInset, top = 3.dp)
            )
        }
        below()
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    level: Int,
    onChange: (Float) -> Unit
) {
    Column(Modifier.padding(start = IndentStep * level)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
                valueText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
        )
    }
}

private data class FontChoice(
    val label: String,
    val preference: AppFontPreference,
    val family: FontFamily?
)

/** Every option is rendered in its own glyphs; custom fonts come from the app's font store. */
@Composable
private fun FontChoices(
    current: AppFontPreference,
    customFonts: List<CustomFontEntity>,
    level: Int,
    onSelect: (AppFontPreference) -> Unit
) {
    // Resolved here, outside `remember`: the builder below is not composable.
    val systemLabel = stringResource(R.string.fork_set_font_system_default)
    val serifLabel = stringResource(R.string.font_serif)
    val sansSerifLabel = stringResource(R.string.fork_set_font_sans_serif)
    val monospaceLabel = stringResource(R.string.fork_set_font_monospace)
    val choices = remember(customFonts, systemLabel, serifLabel, sansSerifLabel, monospaceLabel) {
        buildList {
            add(FontChoice(systemLabel, AppFontPreference.System, null))
            add(FontChoice(serifLabel, AppFontPreference.Serif, FontFamily.Serif))
            add(FontChoice(sansSerifLabel, AppFontPreference.SansSerif, FontFamily.SansSerif))
            add(FontChoice(monospaceLabel, AppFontPreference.Monospace, FontFamily.Monospace))
            customFonts
                .filterNot { it.isDeleted }
                .sortedBy { it.displayName.lowercase() }
                .forEach { font ->
                    val family = runCatching {
                        FontFamily(Font(File(font.path)))
                    }.getOrNull() ?: return@forEach
                    add(FontChoice(font.displayName, AppFontPreference.custom(font.id), family))
                }
        }
    }
    choices.forEach { choice ->
        val selected = current == choice.preference.sanitized()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelect(choice.preference) }
                .padding(start = IndentStep * level, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.width(26.dp), contentAlignment = Alignment.CenterStart) {
                if (selected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = stringResource(R.string.content_desc_selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                choice.label,
                fontFamily = choice.family,
                fontSize = 16.sp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
private fun AddFontRow(level: Int, viewModel: MainViewModel) {
    val pickFontLauncher = rememberFilePickerLauncher(viewModel::importFonts)
    val fontMimeTypes = remember { supportedFontMimeTypes() }
    PillActionRow(
        label = stringResource(R.string.fork_set_add_external_font),
        icon = WbMenuIcons.Add,
        role = MenuRole.Mark,
        level = level,
        opens = true,
        summary = stringResource(R.string.fork_set_add_external_font_summary),
        onClick = { pickFontLauncher.launch(fontMimeTypes) }
    )
}

/**
 * Translated name of a color slot. [WhiteBearSlot.label] stays the English name for code
 * that is not UI; screens show this one.
 */
@Composable
private fun whiteBearSlotLabel(slot: WhiteBearSlot): String = stringResource(
    when (slot) {
        WhiteBearSlot.BACKGROUND -> R.string.fork_set_slot_background
        WhiteBearSlot.SURFACE -> R.string.fork_set_slot_surface
        WhiteBearSlot.SURFACE_HIGH -> R.string.fork_set_slot_surface_high
        WhiteBearSlot.TEXT -> R.string.fork_set_slot_text
        WhiteBearSlot.ACCENT -> R.string.fork_set_slot_accent
        WhiteBearSlot.BORDER -> R.string.fork_set_slot_border
        WhiteBearSlot.NOTE -> R.string.fork_set_slot_note
        WhiteBearSlot.SWITCH_OFF -> R.string.fork_set_slot_switch_off
        WhiteBearSlot.MENU_CONNECT -> R.string.fork_set_slot_menu_connect
        WhiteBearSlot.MENU_MARK -> R.string.fork_set_slot_menu_mark
        WhiteBearSlot.MENU_CONTACT -> R.string.fork_set_slot_menu_contact
        WhiteBearSlot.MENU_SHARE -> R.string.fork_set_slot_menu_share
        WhiteBearSlot.MENU_BLOCK -> R.string.fork_set_slot_menu_block
        WhiteBearSlot.MENU_DELETE -> R.string.fork_set_slot_menu_delete
    }
)

/** Translated name of a page-turn animation style (the chips of [PageTurnAnimationChooser]). */
@Composable
private fun pageTurnAnimationLabel(style: WhiteBearPageTurnAnimation): String = stringResource(
    when (style) {
        WhiteBearPageTurnAnimation.NONE -> R.string.fork_set_page_turn_anim_none
        WhiteBearPageTurnAnimation.SLIDE -> R.string.fork_set_page_turn_anim_slide
        WhiteBearPageTurnAnimation.FADE -> R.string.fork_set_page_turn_anim_fade
        WhiteBearPageTurnAnimation.FLIP -> R.string.fork_set_page_turn_anim_flip
        WhiteBearPageTurnAnimation.CURL -> R.string.fork_set_page_turn_anim_curl
    }
)

/** The boxed entry card injected under the Settings search bar. */
@Composable
fun WhiteBearSettingsEntryRow(onClick: () -> Unit) {
    androidx.compose.material3.OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painterResource(id = R.drawable.palette),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.fork_set_ui_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    stringResource(R.string.fork_set_ui_entry_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
