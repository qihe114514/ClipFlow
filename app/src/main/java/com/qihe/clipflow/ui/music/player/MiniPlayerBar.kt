package com.qihe.clipflow.ui.music.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.qihe.clipflow.data.music.player.MusicPlayer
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

    Box(modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = miniPlayerContentAlpha(revealProgress)
                    val scale = 1f - 0.08f * revealProgress.coerceIn(0f, 1f)
                    scaleX = scale
                    scaleY = scale
                }
                .clickable(onClick = onExpand),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(
                    model = track.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .onGloballyPositioned { onCoverBounds(it.boundsInRoot()) }
                        .graphicsLayer { alpha = if (sharedCoverVisible) 0f else 1f }
                        .clip(RoundedCornerShape(11.dp)),
                )
                Spacer(Modifier.width(10.dp))
                androidx.compose.foundation.layout.Column(
                    Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = 1f - revealProgress.coerceIn(0f, 1f) },
                ) {
                    Text(
                        track.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        track.artists,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier
                        .size(48.dp)
                        .onGloballyPositioned { onPlayButtonBounds(it.boundsInRoot()) }
                        .graphicsLayer { alpha = 1f - revealProgress.coerceIn(0f, 1f) },
                    contentAlignment = Alignment.Center,
                ) {
                    IconButton(onClick = onTogglePlay, modifier = Modifier.size(48.dp)) {
                        AnimatedPlayPauseIcon(
                            isPlaying = state.isPlaying,
                            contentDescription = if (state.isPlaying) "暂停" else "播放",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .graphicsLayer { alpha = 1f - revealProgress.coerceIn(0f, 1f) }
                .align(Alignment.BottomStart)
                .padding(start = 14.dp, end = 14.dp)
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
