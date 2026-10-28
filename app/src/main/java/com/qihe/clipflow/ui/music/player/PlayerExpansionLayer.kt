package com.qihe.clipflow.ui.music.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.qihe.clipflow.ui.component.LocalGlassStyle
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

@Composable
internal fun PlayerExpansionLayer(
    coverUrl: String?,
    progress: Float,
    geometry: PlayerExpansionGeometry,
    viewportWidth: Int,
    viewportHeight: Int,
    backdrop: Backdrop,
) {
    val bounds = expansionBounds(
        geometry.miniBounds,
        Rect(0f, 0f, viewportWidth.toFloat(), viewportHeight.toFloat()),
        progress,
    )
    val cover = expansionBounds(geometry.miniCoverBounds, geometry.coverBounds, progress)
    val density = LocalDensity.current
    val glass = LocalGlassStyle.current.card
    val contrast = LocalGlassStyle.current.contrast
    val shape = RoundedRectangle(with(density) { (20f * (1f - progress)).dp }, RoundedCornerStyle.Continuous)
    Box(
        Modifier
            .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
            .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(contrast = contrast, saturation = 1.45f)
                    blur((glass.extraBlur * (1f - progress) + 28f * progress).dp.toPx())
                    lens(glass.lensBlur.dp.toPx(), glass.refraction.dp.toPx() * (1f - progress))
                },
            )
            .background(Color.Black.copy(alpha = 0.20f + 0.36f * progress), shape)
            .clip(shape),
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
