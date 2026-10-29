package com.qihe.clipflow.ui.music.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.qihe.clipflow.data.music.player.MusicPlayer
import com.qihe.clipflow.ui.component.LocalGlassStyle
import com.qihe.clipflow.ui.component.LocalLiquidBackdrop
import com.qihe.clipflow.ui.icons.AnimatedPlayPauseIcon
import com.qihe.clipflow.ui.theme.NeteaseAccent

@Composable
fun MiniPlayerBar(
    player: MusicPlayer,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
    onCoverBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    onPlayButtonBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    revealProgress: Float = 0f,
    sharedCoverVisible: Boolean = false,
) {
    val state by player.state.collectAsState()
    val track = state.current ?: return
    val positionMs by player.playbackPosition.collectAsState()
    val durationMs = state.durationMs
    val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val backdrop = LocalLiquidBackdrop.current ?: rememberLayerBackdrop()
    val glassStyle = LocalGlassStyle.current
    val glass = glassStyle.card
    val shape = RoundedRectangle(20.dp, RoundedCornerStyle.Continuous)
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val readabilityScrim = if (isDarkSurface) Color.Black.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.28f)

    Box(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = miniPlayerContentAlpha(revealProgress)
                    val scale = 1f - 0.1f * revealProgress.coerceIn(0f, 1f)
                    scaleX = scale
                    scaleY = scale
                }
                .then(if (glass.isOff) {
                    Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f), shape)
                } else {
                    Modifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { shape },
                        effects = {
                            colorControls(contrast = glassStyle.contrast, saturation = 1.45f)
                            if (glass.extraBlur > 0f) blur(glass.extraBlur.dp.toPx() * (1f - revealProgress))
                            lens(glass.lensBlur.dp.toPx(), glass.refraction.dp.toPx() * (1f - revealProgress))
                        },
                    )
                })
                .background(readabilityScrim, shape)
                .clip(shape)
                .graphicsLayer { alpha = if (revealProgress > 0f) 0f else 1f }
                .clickable(onClick = onExpand)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = track.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .onGloballyPositioned { onCoverBounds(it.boundsInRoot()) }
                        .graphicsLayer { alpha = if (sharedCoverVisible) 0f else 1f }
                        .clip(RoundedRectangle(10.dp, RoundedCornerStyle.Continuous)),
                )
                Spacer(Modifier.width(10.dp))
                Column(
                    Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = 1f - revealProgress.coerceIn(0f, 1f) },
                ) {
                    Text(track.name, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp,
                        fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artists, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(
                    Modifier
                        .size(38.dp)
                        .onGloballyPositioned { onPlayButtonBounds(it.boundsInRoot()) }
                        .graphicsLayer { alpha = 1f - revealProgress.coerceIn(0f, 1f) }
                        .clip(CircleShape)
                        .clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedPlayPauseIcon(
                        isPlaying = state.isPlaying,
                        contentDescription = if (state.isPlaying) "暂停" else "播放",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        Box(
            Modifier
                .graphicsLayer { alpha = 1f - revealProgress.coerceIn(0f, 1f) }
                .align(Alignment.BottomStart)
                .padding(start = 14.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = progress
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                }
                .height(2.dp)
                .background(NeteaseAccent),
        )
    }
}
