package com.qihe.clipflow.ui.component

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.tanh

internal data class LiquidButtonDeformation(
    val scaleX: Float,
    val scaleY: Float,
)

internal fun liquidButtonDeformation(
    offset: Offset,
    width: Float,
    height: Float,
    pressProgress: Float,
    maxStretchPx: Float,
): LiquidButtonDeformation {
    if (width <= 0f || height <= 0f) return LiquidButtonDeformation(1f, 1f)
    val horizontal = tanh(offset.x / width * 2f)
    val vertical = tanh(offset.y / height * 2f)
    val stretch = maxStretchPx / height.coerceAtLeast(1f)
    val pressCompression = 0.022f * pressProgress.coerceIn(0f, 1f) *
        (1f - abs(horizontal).coerceAtLeast(abs(vertical)))
    val pressScale = 1f - pressCompression
    return LiquidButtonDeformation(
        scaleX = (pressScale + stretch * abs(horizontal) - stretch * 0.25f * abs(vertical))
            .coerceIn(0.94f, 1.16f),
        scaleY = (pressScale + stretch * abs(vertical) - stretch * 0.25f * abs(horizontal))
            .coerceIn(0.94f, 1.16f),
    )
}
