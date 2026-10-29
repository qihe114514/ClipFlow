package com.qihe.clipflow.ui.music.player

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import kotlin.math.roundToInt

internal fun expansionBounds(start: Rect, end: Rect, progress: Float): Rect {
    val p = progress.coerceIn(0f, 1f)
    return Rect(
        left = start.left + (end.left - start.left) * p,
        top = start.top + (end.top - start.top) * p,
        right = start.right + (end.right - start.right) * p,
        bottom = start.bottom + (end.bottom - start.bottom) * p,
    )
}

internal fun playerRevealAlpha(progress: Float): Float = progress.coerceIn(0f, 1f)

internal fun playerCornerRadius(start: Dp, progress: Float): Dp =
    start * (1f - progress.coerceIn(0f, 1f))

/** A fixed-content viewport whose rounded outline can move without scaling its children. */
internal class PlayerRevealShape(
    private val bounds: Rect,
    private val cornerRadius: Dp,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        if (cornerRadius <= 0.dp) return Outline.Rectangle(bounds)
        return when (
            val outline = RoundedRectangle(cornerRadius, RoundedCornerStyle.Continuous)
                .createOutline(bounds.size, layoutDirection, density)
        ) {
            is Outline.Generic -> Outline.Generic(outline.path.apply { translate(bounds.topLeft) })
            is Outline.Rounded -> Outline.Rounded(
                RoundRect(bounds, outline.roundRect.topLeftCornerRadius),
            )
            is Outline.Rectangle -> Outline.Rounded(
                RoundRect(bounds, CornerRadius(with(density) { cornerRadius.toPx() })),
            )
        }
    }
}

@Composable
internal fun SharedPlayerCover(
    coverUrl: String?,
    start: Rect,
    end: Rect,
    progress: Float,
) {
    val bounds = expansionBounds(start, end, progress)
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
