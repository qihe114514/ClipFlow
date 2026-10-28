package com.qihe.clipflow.ui.icons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun AnimatedIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    active: Boolean = false,
) {
    val progress = remember { Animatable(if (active) 1f else 0f) }
    LaunchedEffect(active) { progress.animateTo(if (active) 1f else 0f, tween(240)) }
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.graphicsLayer {
            val pulse = sin(progress.value * PI.toFloat())
            scaleX = 1f + pulse * 0.08f
            scaleY = scaleX
            rotationZ = pulse * 6f
        },
    )
}

/** Lucide-style outlined play triangle morphing into two equal pause strokes. */
@Composable
fun AnimatedPlayPauseIcon(
    isPlaying: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
) {
    val progress = remember { Animatable(if (isPlaying) 1f else 0f) }
    LaunchedEffect(isPlaying) { progress.animateTo(if (isPlaying) 1f else 0f, tween(280)) }
    Canvas(modifier.semantics { contentDescription?.let { this.contentDescription = it } }) {
        val unit = size.minDimension / 24f
        val stroke = Stroke(unit * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        playPauseStrokes(progress.value).forEach { strokePoints ->
            val path = Path().apply {
                val start = Offset(strokePoints.start.x * unit, strokePoints.start.y * unit)
                val end = Offset(strokePoints.end.x * unit, strokePoints.end.y * unit)
                moveTo(start.x, start.y)
                lineTo(end.x, end.y)
            }
            drawPath(path, tint, style = stroke)
        }
    }
}
