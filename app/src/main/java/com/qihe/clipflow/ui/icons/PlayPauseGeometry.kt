package com.qihe.clipflow.ui.icons

import androidx.compose.ui.geometry.Offset

internal data class IconStroke(val start: Offset, val end: Offset)

internal fun playPauseStrokes(progress: Float): List<IconStroke> {
    val p = progress.coerceIn(0f, 1f)
    fun point(play: Offset, pause: Offset) = Offset(
        play.x + (pause.x - play.x) * p,
        play.y + (pause.y - play.y) * p,
    )
    return listOf(
        Offset(6f, 3f) to Offset(7f, 3f),
        Offset(21f, 12f) to Offset(7f, 12f),
        Offset(21f, 12f) to Offset(17f, 3f),
        Offset(6f, 21f) to Offset(17f, 21f),
        Offset(6f, 21f) to Offset(7f, 21f),
        Offset(6f, 3f) to Offset(7f, 3f),
    ).chunked(2).map { (start, end) ->
        IconStroke(point(start.first, start.second), point(end.first, end.second))
    }
}
