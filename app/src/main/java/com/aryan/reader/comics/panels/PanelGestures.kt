package com.aryan.reader.comics.panels

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker

private enum class PanelGesture { UNDECIDED, SWIPE, TRANSFORM }

/** Taps, sideways swipes, pinches, and pans once the picture is enlarged; everything is consumed. */
internal suspend fun PointerInputScope.detectPanelGestures(state: PanelReaderState) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    down.consume()
    val velocity = VelocityTracker()
    velocity.addPosition(down.uptimeMillis, down.position)
    var gesture = PanelGesture.UNDECIDED
    var travelled = Offset.Zero

    while (true) {
        val event = awaitPointerEvent()
        val cancelled = event.changes.any { it.isConsumed }
        val pressed = event.changes.filter { it.pressed }

        if (cancelled || pressed.isEmpty()) {
            when (gesture) {
                PanelGesture.UNDECIDED -> {
                    val held = event.changes.first().uptimeMillis - down.uptimeMillis
                    if (!cancelled && held < 600L) state.tap(down.position)
                }
                PanelGesture.SWIPE ->
                    if (cancelled) state.dragEnd(0f, 0f) else state.dragEnd(travelled.x, velocity.calculateVelocity().x)
                PanelGesture.TRANSFORM -> state.transformEnd()
            }
            event.changes.forEach { it.consume() }
            break
        }

        if (pressed.size >= 2) {
            gesture = PanelGesture.TRANSFORM
            val centroid = event.calculateCentroid(useCurrent = false)
            if (centroid != Offset.Unspecified) state.transform(centroid, event.calculatePan(), event.calculateZoom())
        } else {
            val finger = pressed.first()
            velocity.addPosition(finger.uptimeMillis, finger.position)
            travelled += finger.positionChange()
            when (gesture) {
                PanelGesture.UNDECIDED -> if (travelled.getDistance() > viewConfiguration.touchSlop) {
                    if (state.isZoomed) {
                        gesture = PanelGesture.TRANSFORM
                    } else {
                        gesture = PanelGesture.SWIPE
                        state.drag(travelled.x)
                    }
                }
                PanelGesture.SWIPE -> state.drag(travelled.x)
                PanelGesture.TRANSFORM -> state.transform(finger.position, finger.positionChange(), 1f)
            }
        }
        event.changes.forEach { it.consume() }
    }
}
