package com.aryan.reader.comics.panels

import android.os.SystemClock
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/** A page as it is drawn. */
internal class PanelFrame(val page: PanelPage, val pose: PanelPose, val crop: PanelCrop?)

/** Where the guided reading is and what it shows. Everything runs on the main thread. */
@Stable
internal class PanelReaderState(
    private val loader: PanelPageLoader,
    private val pageCount: Int,
    private val scope: CoroutineScope,
    private val initialPage: Int,
    private val initialPanel: Int,
    initialSettings: PanelReaderSettings,
) {
    var onPageChanged: (Int) -> Unit = {}
    var onFinished: () -> Unit = {}
    var animationsEnabled = true

    var settings by mutableStateOf(initialSettings)
        private set
    var page by mutableIntStateOf(initialPage)
        private set
    var panels by mutableStateOf<List<PanelRect>>(emptyList())
        private set
    var steps by mutableStateOf<List<PanelStep>>(emptyList())
        private set
    var stepIndex by mutableIntStateOf(0)
        private set
    var content by mutableStateOf<PanelPage?>(null)
        private set
    var isLoading by mutableStateOf(true)
        private set

    /** The whole page shown for a moment, on top of the current stop. */
    var isOverview by mutableStateOf(false)
        private set
    var controlsVisible by mutableStateOf(false)

    // Read while drawing only, so that moving the camera recomposes nothing.
    private var pose by mutableStateOf(PanelPose(PanelView(0f, 0f, 1f), FULL_PAGE, 1f))
    private var crop by mutableStateOf<PanelCrop?>(null)
    var outgoing by mutableStateOf<PanelFrame?>(null)
        private set

    /** Progress of a page turn, and the side the new page comes from: 1 for the right, -1 for the left. */
    var turn by mutableFloatStateOf(1f)
        private set
    var turnSide = 1
        private set

    var viewport by mutableStateOf(PanelViewport.None)
        private set

    val step: PanelStep? get() = steps.getOrNull(stepIndex)
    val frame: PanelFrame? get() = content?.let { PanelFrame(it, pose, crop) }
    val hasPanels: Boolean get() = steps.any { it.panelIndex >= 0 }

    private var pendingPage = initialPage
    private var loadingSince = 0L
    private var motion: Job? = null
    private var controlsTap: Job? = null
    private var dragOrigin: PanelView? = null

    fun start() {
        if (content == null && motion == null) show(initialPage, atEnd = false, panel = initialPanel)
    }

    private val travelMillis: Int get() = if (animationsEnabled) settings.speed.travelMillis else 0

    fun next() = move(forward = true)

    fun previous() = move(forward = false)

    private fun move(forward: Boolean) {
        if (isLoading) {
            // An impatient tap must not skip a page that is about to appear, but a stuck page can be left.
            if (SystemClock.uptimeMillis() - loadingSince < 1500) return
            val target = pendingPage + if (forward) 1 else -1
            if (target in 0 until pageCount) show(target, atEnd = !forward)
            return
        }
        if (steps.isEmpty()) return
        val move = if (forward) {
            nextPanelMove(page, stepIndex, steps.size, pageCount)
        } else {
            previousPanelMove(page, stepIndex)
        }
        when (move) {
            is PanelMove.Step -> goToStep(move.index)
            is PanelMove.Page -> show(move.page, move.atEnd)
            PanelMove.None -> settle()
            PanelMove.Finished -> {
                settle()
                onFinished()
            }
        }
    }

    private fun goToStep(index: Int) {
        val content = content ?: return
        stepIndex = index
        isOverview = false
        travelTo(poseOf(content, steps[index]))
    }

    private fun show(target: Int, atEnd: Boolean, panel: Int = -1) {
        stopMotion()
        val forward = target >= page
        pendingPage = target
        loadingSince = SystemClock.uptimeMillis()
        isLoading = true
        loader.retainAround(target)
        motion = scope.launch {
            val loaded = loader.request(target, settings.rightToLeft).await()
            val found = loader.panels(loaded, settings.rightToLeft)
            snapshotFlow { viewport }.first { it.isUsable }

            val before = frame
            val newSteps = stepsOf(loaded, found)
            val index = when {
                panel >= 0 -> newSteps.indexOfFirst { it.panelIndex == panel }.coerceAtLeast(0)
                atEnd -> newSteps.lastIndex
                else -> 0
            }
            val targetPose = poseOf(loaded, newSteps[index])
            panels = found
            steps = newSteps
            stepIndex = index
            content = loaded
            crop = null
            page = target
            isOverview = false
            isLoading = false
            pose = if (before == null) pageFitPose(loaded) else targetPose
            if (before != null) onPageChanged(target)

            for (neighbour in if (forward) listOf(target + 1, target - 1) else listOf(target - 1, target + 1)) {
                if (neighbour in 0 until pageCount) loader.request(neighbour, settings.rightToLeft)
            }

            if (before == null) {
                travel(targetPose, travelMillis)
            } else if (travelMillis > 0) {
                turnSide = if (forward != settings.rightToLeft) 1 else -1
                turn = 0f
                outgoing = before
                animate(0f, 1f, animationSpec = tween(travelMillis, easing = TravelEasing)) { value, _ -> turn = value }
                turn = 1f
                outgoing = null
            }
        }
    }

    /** Leaves the picture as it is, a page turn being completed at once. */
    private fun stopMotion() {
        motion?.cancel()
        motion = null
        outgoing = null
        turn = 1f
        dragOrigin = null
    }

    private fun travelTo(target: PanelPose) {
        stopMotion()
        val millis = travelMillis
        if (millis <= 0) pose = target else motion = scope.launch { travel(target, millis) }
    }

    private suspend fun travel(target: PanelPose, millis: Int) {
        val start = pose
        if (millis > 0 && start != target) {
            animate(0f, 1f, animationSpec = tween(millis, easing = TravelEasing)) { value, _ ->
                pose = lerp(start, target, value)
            }
        }
        pose = target
    }

    /** Back to the framing of the current stop. */
    private fun settle() {
        restPose()?.let(::travelTo)
    }

    private fun restPose(): PanelPose? {
        val content = content ?: return null
        val step = step ?: return null
        val rest = poseOf(content, step)
        return if (isOverview) PanelPose(pageFitPose(content).view, step.lit, OVERVIEW_DIM) else rest
    }

    private fun poseOf(page: PanelPage, step: PanelStep): PanelPose {
        val margin = if (step.panelIndex >= 0) PANEL_MARGIN_DP * viewport.density else 0f
        return PanelPose(fitPanelView(step.frame, page.width, page.height, viewport, margin), step.lit, 1f)
    }

    private fun pageFitPose(page: PanelPage) =
        PanelPose(fitPanelView(FULL_PAGE, page.width, page.height, viewport, 0f), FULL_PAGE, 1f)

    private fun stepsOf(page: PanelPage, panels: List<PanelRect>): List<PanelStep> =
        if (page.bitmap == null) {
            listOf(PanelStep(PanelStepKind.WHOLE_PAGE, FULL_PAGE, FULL_PAGE))
        } else {
            buildPanelSteps(panels, page.width, page.height, viewport, settings.wholePageFirst, settings.rightToLeft)
        }

    fun updateViewport(value: PanelViewport) {
        if (value == viewport) return
        viewport = value
        if (!value.isUsable) return
        val content = content ?: return
        rebuildSteps(content)
        if (!isLoading) stopMotion()
        restPose()?.let { pose = it }
    }

    private fun rebuildSteps(content: PanelPage) {
        val old = step
        val newSteps = stepsOf(content, panels)
        stepIndex = matchPanelStep(old, newSteps)
        steps = newSteps
    }

    fun updateSettings(value: PanelReaderSettings) {
        val old = settings
        if (value == old) return
        settings = value
        val content = content
        if (isLoading || content == null) return
        if (value.rightToLeft != old.rightToLeft) {
            stopMotion()
            motion = scope.launch {
                panels = loader.panels(content, value.rightToLeft)
                rebuildSteps(content)
                restPose()?.let { travel(it, travelMillis) }
            }
        } else if (value.wholePageFirst != old.wholePageFirst) {
            rebuildSteps(content)
            settle()
        }
    }

    // Gestures

    val isZoomed: Boolean
        get() {
            val rest = restPose() ?: return false
            return motion?.isActive != true && pose.view.scale > rest.view.scale * 1.05f
        }

    fun tap(position: Offset) {
        val content = content
        if (isOverview && content != null) {
            leaveOverview(content, position)
            return
        }
        when (panelTapZone(position.x, viewport.width, settings.rightToLeft)) {
            PanelTapZone.NEXT -> next()
            PanelTapZone.PREVIOUS -> previous()
            PanelTapZone.CONTROLS -> {
                // Only this zone waits for a second tap: going on must answer at once.
                val waiting = controlsTap
                if (waiting?.isActive == true) {
                    waiting.cancel()
                    controlsTap = null
                    toggleOverview(position)
                } else {
                    controlsTap = scope.launch {
                        delay(DOUBLE_TAP_MILLIS)
                        controlsVisible = !controlsVisible
                    }
                }
            }
        }
    }

    /** From the whole page, a panel can be picked directly. */
    private fun leaveOverview(content: PanelPage, position: Offset) {
        val x = pose.view.toPageX(position.x, viewport) / content.width
        val y = pose.view.toPageY(position.y, viewport) / content.height
        val picked = steps.withIndex()
            .filter { (_, step) -> step.panelIndex >= 0 && step.part == 0 && step.lit.contains(x, y) }
            .minByOrNull { (_, step) -> step.lit.width * step.lit.height }
        goToStep(picked?.index ?: stepIndex)
    }

    /** Whole page or panel; on a page without panels, closer or back at [position]. */
    fun toggleOverview(position: Offset? = null) {
        val content = content ?: return
        val rest = restPose() ?: return
        if (isLoading || content.bitmap == null) return
        when {
            isOverview -> goToStep(stepIndex)
            (step?.panelIndex ?: -1) >= 0 -> {
                isOverview = true
                settle()
            }
            hasPanels -> goToStep(steps.indexOfFirst { it.panelIndex >= 0 })
            isZoomed -> settle()
            else -> {
                val at = position ?: Offset(viewport.centerX, viewport.centerY)
                val view = transformPanelView(
                    pose.view, rest.view, content.width, content.height, viewport,
                    at.x, at.y, viewport.centerX - at.x, viewport.centerY - at.y, 2f,
                )
                travelTo(rest.copy(view = view))
            }
        }
    }

    fun transform(centroid: Offset, pan: Offset, zoom: Float) {
        val content = content ?: return
        if (isLoading || content.bitmap == null) return
        val rest = restPose() ?: return
        stopMotion()
        pose = pose.copy(
            view = transformPanelView(
                pose.view, rest.view, content.width, content.height, viewport,
                centroid.x, centroid.y, pan.x, pan.y, zoom,
            )
        )
    }

    /** A pinch that closes shows the whole page; one that ends near the framing falls back to it. */
    fun transformEnd() {
        if (isLoading) return
        val rest = restPose() ?: return
        val ratio = pose.view.scale / rest.view.scale
        when {
            ratio < 0.88f && !isOverview && (step?.panelIndex ?: -1) >= 0 -> toggleOverview()
            ratio <= 1.05f -> settle()
        }
    }

    /** The picture leans with the finger before the swipe is decided. */
    fun drag(dx: Float) {
        if (isLoading) return
        if (dragOrigin == null) {
            stopMotion()
            dragOrigin = pose.view
        }
        val origin = dragOrigin ?: return
        pose = pose.copy(view = origin.copy(centerX = origin.centerX - dx * 0.35f / origin.scale))
    }

    fun dragEnd(dx: Float, velocityX: Float) {
        dragOrigin = null
        val far = 56f * viewport.density
        val flung = velocityX * dx > 0 && abs(velocityX) > 700f * viewport.density
        val decided = abs(dx) > far || (flung && abs(dx) > far / 4)
        if (!decided) {
            if (!isLoading) settle()
        } else if ((dx < 0) != settings.rightToLeft) {
            next()
        } else {
            previous()
        }
    }

    /** Renders what is on screen in full detail once the camera rests. */
    suspend fun sharpenAtRest() {
        snapshotFlow {
            // Not during a page turn, which would stutter.
            if (outgoing == null) Triple(content, pose.view, viewport) else null
        }.collectLatest { shown ->
            val (page, view, viewport) = shown ?: return@collectLatest
            if (page?.bitmap == null || !viewport.isUsable) return@collectLatest
            delay(150)
            val scale = min(view.scale, page.maxDetail)
            if (scale <= 1.1f) return@collectLatest
            val area = visiblePageArea(view, page.width, page.height, viewport) ?: return@collectLatest
            val current = crop
            if (current != null && current.page === page && current.scale >= scale * 0.9f && current.area.covers(area)) {
                return@collectLatest
            }
            loader.crop(page, area, scale)?.let { crop = it }
        }
    }

    private fun PanelRect.covers(other: PanelRect): Boolean =
        left <= other.left + 1f && top <= other.top + 1f && right >= other.right - 1f && bottom >= other.bottom - 1f

    private companion object {
        val TravelEasing = CubicBezierEasing(0.35f, 0f, 0.15f, 1f)
        const val PANEL_MARGIN_DP = 10f
        const val OVERVIEW_DIM = 0.55f
        const val DOUBLE_TAP_MILLIS = 260L
    }
}
