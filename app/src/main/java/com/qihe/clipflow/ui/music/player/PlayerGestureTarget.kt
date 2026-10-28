package com.qihe.clipflow.ui.music.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

internal fun shouldExpandPlayer(
    progress: Float,
    velocityY: Float,
    wasExpanded: Boolean,
): Boolean {
    if (velocityY <= -700f) return true
    if (velocityY >= 700f) return false
    val threshold = if (wasExpanded) 0.65f else 0.35f
    return progress > threshold
}

@Composable
internal fun PlayerGestureTarget(
    bounds: Rect,
    onDrag: (Float) -> Unit,
    onDragEnd: (velocityY: Float) -> Unit,
    onTap: ((androidx.compose.ui.geometry.Offset) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val latestDrag = rememberUpdatedState(onDrag)
    val latestEnd = rememberUpdatedState(onDragEnd)
    val latestTap = rememberUpdatedState(onTap)
    Box(
        Modifier
            .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
            .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    val drag = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ ->
                        change.consume()
                    }
                    if (drag == null) {
                        latestTap.value?.invoke(down.position + bounds.topLeft)
                    } else {
                        var dragging = true
                        while (dragging) {
                            dragging = drag(drag.id) { change ->
                                val delta = change.positionChange()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                change.consume()
                                latestDrag.value(delta.y)
                            }
                        }
                        latestEnd.value(tracker.calculateVelocity().y)
                    }
                }
            },
    )
}
