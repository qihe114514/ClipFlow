package com.qihe.clipflow.ui.music.player

import androidx.compose.ui.geometry.Rect

internal fun expansionBounds(start: Rect, end: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    return Rect(
        left = start.left + (end.left - start.left) * p,
        top = start.top + (end.top - start.top) * p,
        right = start.right + (end.right - start.right) * p,
        bottom = start.bottom + (end.bottom - start.bottom) * p,
    )
}

internal fun unscaledPlayerBounds(
    bounds: Rect,
    originX: Float,
    originY: Float,
    scaleX: Float,
    scaleY: Float,
): Rect {
    val safeScaleX = scaleX.takeIf { it > 0f } ?: 1f
    val safeScaleY = scaleY.takeIf { it > 0f } ?: 1f
    return Rect(
        (bounds.left - originX) / safeScaleX,
        (bounds.top - originY) / safeScaleY,
        (bounds.right - originX) / safeScaleX,
        (bounds.bottom - originY) / safeScaleY,
    )
}
