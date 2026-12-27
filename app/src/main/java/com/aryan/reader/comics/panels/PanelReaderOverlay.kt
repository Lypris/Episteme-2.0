package com.aryan.reader.comics.panels

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.aryan.reader.shared.ui.InkIcons
import com.aryan.reader.R
import com.aryan.reader.TooltipIconButton
import com.aryan.reader.pdf.ReaderDocument
import com.aryan.reader.shared.ui.rememberReaderMotionPolicy
import kotlinx.coroutines.delay

/**
 * Guided reading: the album panel by panel, over the normal reader. The camera travels from one panel to the next
 * and the rest of the page is dimmed. [initialPage] is only read when the overlay opens.
 */
@Composable
internal fun PanelReaderOverlay(
    document: ReaderDocument,
    bookId: String,
    pageCount: Int,
    initialPage: Int,
    colorFilter: ColorFilter?,
    onPageChanged: (Int) -> Unit,
    onExit: (page: Int) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val preferences = remember(context) { PanelReaderPreferences(context) }
    // Kept so that a recreated screen comes back to the same panel.
    var savedPage by rememberSaveable(bookId) { mutableIntStateOf(initialPage) }
    var savedPanel by rememberSaveable(bookId) { mutableIntStateOf(-1) }
    val state = remember(document, bookId, pageCount) {
        val metrics = context.resources.displayMetrics
        PanelReaderState(
            loader = PanelPageLoader(document, scope, metrics.widthPixels.toLong() * metrics.heightPixels),
            pageCount = pageCount,
            scope = scope,
            initialPage = savedPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)),
            initialPanel = savedPanel,
            initialSettings = preferences.load(bookId),
        )
    }
    val motionPolicy = rememberReaderMotionPolicy()
    SideEffect {
        state.onPageChanged = onPageChanged
        state.onFinished = onFinished
        state.animationsEnabled = motionPolicy.animationsEnabled
    }
    LaunchedEffect(state) { state.start() }
    LaunchedEffect(state) { state.sharpenAtRest() }
    LaunchedEffect(state) {
        snapshotFlow { state.page to (state.step?.panelIndex ?: -1) }.collect { (page, panel) ->
            if (state.content != null) {
                savedPage = page
                savedPanel = panel
            }
        }
    }

    var size by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val cutout = WindowInsets.displayCutout
    val viewport = PanelViewport(
        width = size.width.toFloat(),
        height = size.height.toFloat(),
        density = density.density,
        insetLeft = cutout.getLeft(density, direction).toFloat(),
        insetTop = cutout.getTop(density).toFloat(),
        insetRight = cutout.getRight(density, direction).toFloat(),
        insetBottom = cutout.getBottom(density).toFloat(),
    )
    LaunchedEffect(state, viewport) { state.updateViewport(viewport) }

    var showOptions by remember { mutableStateOf(false) }
    var showHint by remember { mutableStateOf(!preferences.hintShown) }
    val closeHint = {
        showHint = false
        preferences.hintShown = true
    }
    val exit by rememberUpdatedState { onExit(state.page) }
    BackHandler { exit() }

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(showOptions) { if (!showOptions) runCatching { focusRequester.requestFocus() } }

    val nextLabel = stringResource(R.string.comics_panel_next)
    val previousLabel = stringResource(R.string.comics_panel_previous)
    val controlsLabel = stringResource(R.string.comics_panel_show_controls)
    val position = panelPositionText(state, pageCount)

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
            .onSizeChanged { size = it }
            .testTag("PanelReaderOverlay")
            .onPreviewKeyEvent { event -> handlePanelKey(event.nativeKeyEvent, state, context) }
            .semantics { isTraversalGroup = true },
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .focusRequester(focusRequester)
                .focusable()
                .pointerInput(state) { detectPanelGestures(state) }
                .semantics {
                    contentDescription = position
                    liveRegion = LiveRegionMode.Polite
                    onClick(nextLabel) {
                        state.next()
                        true
                    }
                    customActions = listOf(
                        CustomAccessibilityAction(nextLabel) {
                            state.next()
                            true
                        },
                        CustomAccessibilityAction(previousLabel) {
                            state.previous()
                            true
                        },
                        CustomAccessibilityAction(controlsLabel) {
                            state.controlsVisible = !state.controlsVisible
                            true
                        },
                    )
                },
        ) { drawPanelReader(state, colorFilter) }

        PanelReaderMessages(state, Modifier.align(Alignment.Center))

        PanelReaderControls(
            state = state,
            pageCount = pageCount,
            held = showOptions,
            onClose = { exit() },
            onOptions = { showOptions = true },
            modifier = Modifier.fillMaxSize(),
        )

        if (showHint) PanelReaderHint(state.settings.rightToLeft, closeHint, Modifier.fillMaxSize())
    }

    if (showOptions) {
        PanelReaderOptionsSheet(
            settings = state.settings,
            onChange = {
                state.updateSettings(it)
                preferences.save(bookId, it)
            },
            onDismiss = { showOptions = false },
        )
    }
}

/** The toolbar button that starts the guided reading. */
@Composable
internal fun PanelReaderButton(active: Boolean, onClick: () -> Unit) {
    TooltipIconButton(
        active = active,
        text = stringResource(R.string.comics_panel_title),
        description = stringResource(R.string.comics_panel_tooltip),
        onClick = onClick,
    ) {
        Icon(
            InkIcons.Panels,
            contentDescription = stringResource(R.string.comics_panel_title),
            tint = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun panelPositionText(state: PanelReaderState, pageCount: Int): String {
    val page = stringResource(R.string.comics_panel_page_of, state.page + 1, pageCount)
    val panel = panelStepText(state) ?: return page
    return stringResource(R.string.comics_panel_position, page, panel)
}

/** "Panel 2 of 6", or null on a page without panels. */
@Composable
internal fun panelStepText(state: PanelReaderState): String? {
    val step = state.step
    return when {
        !state.hasPanels -> null
        state.isOverview || step == null || step.panelIndex < 0 -> stringResource(R.string.comics_panel_whole_page)
        else -> stringResource(R.string.comics_panel_panel_of, step.panelIndex + 1, state.panels.size)
    }
}

@Composable
private fun PanelReaderMessages(state: PanelReaderState, modifier: Modifier) {
    var showSpinner by remember { mutableStateOf(false) }
    LaunchedEffect(state.isLoading) {
        showSpinner = false
        if (state.isLoading) {
            delay(300)
            showSpinner = true
        }
    }
    if (showSpinner) {
        CircularProgressIndicator(modifier, color = Color.White)
    } else if (!state.isLoading && state.content?.bitmap == null) {
        Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.comics_panel_page_failed),
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.comics_panel_page_failed_hint),
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** Volume keys, arrows and page keys. While music plays the volume keys keep their meaning. */
private fun handlePanelKey(event: KeyEvent, state: PanelReaderState, context: Context): Boolean {
    val isVolume = event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || event.keyCode == KeyEvent.KEYCODE_VOLUME_UP
    if (isVolume && (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.isMusicActive == true) return false
    val forward = when (event.keyCode) {
        KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_SPACE -> true
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_PAGE_UP -> false
        KeyEvent.KEYCODE_DPAD_RIGHT -> !state.settings.rightToLeft
        KeyEvent.KEYCODE_DPAD_LEFT -> state.settings.rightToLeft
        else -> return false
    }
    // With the controls on screen, the arrows and the space bar belong to the buttons.
    if (!isVolume && state.controlsVisible) return false
    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
        if (forward) state.next() else state.previous()
    }
    return true
}

private fun DrawScope.drawPanelReader(state: PanelReaderState, colorFilter: ColorFilter?) {
    val viewport = state.viewport
    val frame = state.frame ?: return
    if (!viewport.isUsable) return
    val strength = state.settings.dim.alpha
    val outgoing = state.outgoing
    if (outgoing == null) {
        drawPanelFrame(frame, viewport, 0f, strength, colorFilter)
    } else {
        val travel = (size.width + PAGE_GAP_DP.dp.toPx()) * state.turnSide
        drawPanelFrame(outgoing, viewport, -travel * state.turn, strength, colorFilter)
        drawPanelFrame(frame, viewport, travel * (1f - state.turn), strength, colorFilter)
    }
}

private fun DrawScope.drawPanelFrame(
    frame: PanelFrame,
    viewport: PanelViewport,
    offsetX: Float,
    dimStrength: Float,
    colorFilter: ColorFilter?,
) {
    val page = frame.page
    val image = page.image ?: return
    val view = frame.pose.view
    val left = view.toScreenX(0f, viewport) + offsetX
    val top = view.toScreenY(0f, viewport)
    val width = page.width * view.scale
    val height = page.height * view.scale

    clipRect(offsetX, 0f, offsetX + size.width, size.height) {
        drawScaledImage(image, left, top, view.scale, colorFilter)
        frame.crop?.takeIf { it.page === page }?.let { crop ->
            drawScaledImage(
                crop.image,
                left + crop.area.left * view.scale,
                top + crop.area.top * view.scale,
                view.scale / crop.scale,
                colorFilter,
            )
        }
        val dim = dimStrength * frame.pose.dim
        if (dim > 0f) {
            val lit = frame.pose.lit
            clipRect(
                left + lit.left * width,
                top + lit.top * height,
                left + lit.right * width,
                top + lit.bottom * height,
                ClipOp.Difference,
            ) {
                drawRect(Color.Black, Offset(left - 1f, top - 1f), Size(width + 2f, height + 2f), alpha = dim)
            }
        }
    }
}

private fun DrawScope.drawScaledImage(image: ImageBitmap, x: Float, y: Float, scale: Float, colorFilter: ColorFilter?) =
    withTransform({
        translate(x, y)
        scale(scale, scale, Offset.Zero)
    }) { drawImage(image, colorFilter = colorFilter) }

private const val PAGE_GAP_DP = 24
