package com.qihe.clipflow.ui.music.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import kotlin.math.roundToInt

internal data class PlayerExpansionGeometry(
    val miniBounds: Rect,
    val miniCoverBounds: Rect,
    val coverBounds: Rect,
)

internal fun expansionBounds(start: Rect, end: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    return Rect(
        left = start.left + (end.left - start.left) * p,
        top = start.top + (end.top - start.top) * p,
        right = start.right + (end.right - start.right) * p,
        bottom = start.bottom + (end.bottom - start.bottom) * p,
    )
}

@Composable
internal fun PlayerExpansionLayer(
    coverUrl: String?,
    progress: Float,
    geometry: PlayerExpansionGeometry,
    viewportWidth: Int,
    viewportHeight: Int,
) {
    val bounds = expansionBounds(
        geometry.miniBounds,
        Rect(0f, 0f, viewportWidth.toFloat(), viewportHeight.toFloat()),
        progress,
    )
    val cover = expansionBounds(geometry.miniCoverBounds, geometry.coverBounds, progress)
    val density = LocalDensity.current
    Box(
        Modifier
            .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
            .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
            .clip(RoundedRectangle(with(density) { (20f * (1f - progress)).dp }, RoundedCornerStyle.Continuous)),
    ) {
        if (progress > 0.01f) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = progress }
                    .blur(with(density) { (48f * progress).dp }),
            )
        }
    }
    AsyncImage(
        model = coverUrl,
        contentDescription = "专辑封面",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .offset { IntOffset(cover.left.roundToInt(), cover.top.roundToInt()) }
            .size(with(density) { cover.width.toDp() }, with(density) { cover.height.toDp() })
            .clip(RoundedRectangle(with(density) { (10f + 10f * progress).dp }, RoundedCornerStyle.Continuous)),
    )
}
