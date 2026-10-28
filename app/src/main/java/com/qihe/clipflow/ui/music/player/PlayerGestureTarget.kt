package com.qihe.clipflow.ui.music.player

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

@Composable
internal fun PlayerGestureTarget(
    bounds: Rect,
    onDrag: (Float) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
) {
    val density = LocalDensity.current
    val latestStart = rememberUpdatedState(onDragStart)
    val latestDrag = rememberUpdatedState(onDrag)
    val latestEnd = rememberUpdatedState(onDragEnd)
    Box(
        Modifier
            .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
            .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { latestStart.value() },
                    onDragEnd = { latestEnd.value() },
                    onDragCancel = { latestEnd.value() },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        latestDrag.value(amount)
                    },
                )
            },
    )
}
