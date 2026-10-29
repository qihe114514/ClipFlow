package com.qihe.clipflow.ui.icons

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp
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

@Composable
fun AnimatedIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    active: Boolean = false,
) {
    val scale by animateFloatAsState(
        targetValue = if (active) 1.04f else 1f,
        animationSpec = tween(180, easing = com.qihe.clipflow.ui.theme.ClipFlowMotion.EmphasizedEasing),
        label = "iconSwitchScale",
    )
    val blur = remember { Animatable(0f) }
    LaunchedEffect(active) {
        blur.snapTo(0.5f)
        blur.animateTo(0f, tween(160))
    }
    Crossfade(
        targetState = imageVector,
        animationSpec = tween(180, easing = com.qihe.clipflow.ui.theme.ClipFlowMotion.EmphasizedEasing),
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }.blur(blur.value.dp),
        label = "iconCrossfade",
    ) { icon ->
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.fillMaxSize(),
        )
    }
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
