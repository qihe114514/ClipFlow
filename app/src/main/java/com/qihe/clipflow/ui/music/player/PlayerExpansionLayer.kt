package com.qihe.clipflow.ui.music.player

import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.qihe.clipflow.ui.component.GlassStyle
import kotlin.math.roundToInt

internal fun playerContainerBounds(start: Rect, end: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    val width = start.width + (end.width - start.width) * EaseInCubic.transform(p)
    val height = start.height + (end.height - start.height) * p
    val centerX = start.center.x + (end.center.x - start.center.x) * p
    val centerY = start.center.y + (end.center.y - start.center.y) * p
    return Rect(centerX - width / 2f, centerY - height / 2f, centerX + width / 2f, centerY + height / 2f)
}

internal fun playerArtworkBounds(start: Rect, end: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    val width = start.width + (end.width - start.width) * p
    val height = start.height + (end.height - start.height) * p
    val centerX = start.center.x + (end.center.x - start.center.x) * EaseOutCubic.transform(p)
    val centerY = start.center.y + (end.center.y - start.center.y) * EaseOut.transform(p)
    return Rect(centerX - width / 2f, centerY - height / 2f, centerX + width / 2f, centerY + height / 2f)
}

internal fun playerRevealAlpha(progress: Float): Float = EaseInCubic.transform(progress.coerceIn(0f, 1f))

internal fun miniPlayerContentAlpha(progress: Float): Float =
    1f - EaseOutCubic.transform((progress.coerceIn(0f, 1f) * 2f).coerceIn(0f, 1f))

internal fun playerCornerRadius(start: Dp, progress: Float): Dp =
    start * (1f - progress.coerceIn(0f, 1f))

internal class PlayerRevealShape(
    private val bounds: Rect,
    private val cornerRadius: Dp,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        RoundedRectangle(cornerRadius.coerceAtLeast(0.dp), RoundedCornerStyle.Continuous)
            .createOutline(bounds.size, layoutDirection, density)
}

@Composable
internal fun PlayerExpansionGlass(
    bounds: Rect,
    corner: Dp,
    backdrop: Backdrop,
    glassStyle: GlassStyle,
    coverUrl: String?,
    progress: Float,
) {
    val density = LocalDensity.current
    val glass = glassStyle.card
    val shape = RoundedRectangle(corner, RoundedCornerStyle.Continuous)
    val isDark = androidx.compose.material3.MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val scrim = if (isDark) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.28f)
    androidx.compose.foundation.layout.Box(
        Modifier
            .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
            .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    colorControls(contrast = glassStyle.contrast, saturation = 1.45f)
                    if (glass.extraBlur > 0f) blur(glass.extraBlur.dp.toPx())
                    lens(glass.lensBlur.dp.toPx(), glass.refraction.dp.toPx())
                },
                onDrawSurface = { drawRect(scrim) },
            )
            .clip(shape),
    ) {
        val reveal = playerRevealAlpha(progress)
        if (coverUrl != null) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = reveal }
                    .blur(48.dp),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = reveal * 0.30f),
                        Color.Black.copy(alpha = reveal * 0.68f),
                        Color.Black.copy(alpha = reveal * 0.90f),
                    ),
                ),
            ),
        )
    }
}

@Composable
internal fun SharedPlayerCover(
    coverUrl: String?,
    start: Rect,
    end: Rect,
    progress: Float,
) {
    val bounds = playerArtworkBounds(start, end, progress)
    if (bounds.width <= 0f || bounds.height <= 0f) return
    val density = LocalDensity.current
    val corner = 10.dp + 10.dp * progress.coerceIn(0f, 1f)
    AsyncImage(
        model = coverUrl,
        contentDescription = "专辑封面",
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
            .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
            .clip(RoundedRectangle(corner, RoundedCornerStyle.Continuous)),
    )
}
