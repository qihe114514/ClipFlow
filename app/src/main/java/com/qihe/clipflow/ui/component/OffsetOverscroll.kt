package com.qihe.clipflow.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.withSign

internal fun dampedOverscrollOffset(value: Float, viewport: Float): Float {
    if (viewport <= 0f) return 0f
    val progress = value / viewport
    val magnitude = 1f - (2f / 3f * abs(progress) * abs(progress) + 1f) * exp(-abs(progress))
    return magnitude.withSign(progress) * viewport
}

/** A direct nested-scroll boundary effect, independent of platform edge effects. */
@Composable
fun Modifier.clipFlowOverscroll(state: ScrollableState): Modifier {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val connection = remember(state, scope) {
        object : NestedScrollConnection {
            var releaseJob: Job? = null

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y == 0f) return Offset.Zero
                releaseJob?.cancel()
                val current = offset.value
                val intoBoundary = (available.y > 0f && !state.canScrollBackward) ||
                    (available.y < 0f && !state.canScrollForward)
                val consumed = when {
                    current != 0f && available.y.sign != current.sign -> {
                        val returnToRest = -current
                        if (available.y > 0f) available.y.coerceAtMost(returnToRest)
                        else available.y.coerceAtLeast(returnToRest)
                    }
                    intoBoundary -> available.y
                    else -> 0f
                }
                if (consumed != 0f) {
                    scope.launch { offset.snapTo(offset.value + consumed) }
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (offset.value == 0f) return Velocity.Zero
                releaseJob?.cancel()
                releaseJob = scope.launch {
                    offset.animateTo(
                        0f,
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 300f),
                        initialVelocity = available.y,
                    )
                }
                return Velocity(0f, available.y)
            }
        }
    }
    return nestedScroll(connection).graphicsLayer {
        translationY = dampedOverscrollOffset(offset.value, size.height)
    }
}
