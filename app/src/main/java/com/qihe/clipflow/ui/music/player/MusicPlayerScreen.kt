package com.qihe.clipflow.ui.music.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.qihe.clipflow.data.music.player.MusicPlayer
import com.qihe.clipflow.data.music.player.PlayerUiState
import com.qihe.clipflow.data.music.player.RepeatMode
import com.qihe.clipflow.ui.component.LiquidButton
import com.qihe.clipflow.ui.components.GlassCard
import com.qihe.clipflow.ui.components.GlassIconButton
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.music.lyric.AmllLyricView
import com.qihe.clipflow.ui.theme.NeteaseAccent

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
}

/**
 * Apple Music 风格全屏播放器。
 *
 * 布局自上而下：收起按钮 / 大封面 / 标题与歌手 / 歌词 / 进度条 / 控制区。
 * 封面背景用同一张图做高斯模糊铺底，营造 Apple Music 的沉浸感；
 * 歌词区在封面区域点击后切换显示（封面 ↔ 歌词），与 Apple Music 一致。
 */
@Composable
fun MusicPlayerScreen(
    player: MusicPlayer,
    state: PlayerUiState,
    onBack: () -> Unit,
) {
    var showLyrics by remember { mutableStateOf(false) }
    val track = state.current

    Box(Modifier.fillMaxSize()) {
        // 背景：封面放大后高斯模糊，再叠深色渐变，保证白字可读。
        AsyncImage(
            model = track?.coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(48.dp)
                .background(Color.Black),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.30f),
                            Color.Black.copy(alpha = 0.68f),
                            Color.Black.copy(alpha = 0.90f),
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
        ) {
            // ========== 顶部：收起 ==========
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassIconButton(
                    icon = ClipFlowIcons.ChevronDown,
                    contentDescription = "收起播放器",
                    onClick = onBack,
                )
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "正在播放",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 12.sp,
                    )
                    Text(
                        text = when {
                            state.lyricLoading -> "歌词加载中"
                            state.lyric.isWordLevel -> state.lyric.source.label
                            state.lyric.isEmpty -> "无歌词"
                            else -> state.lyric.source.label
                        } + (state.streamBitrateKbps?.let { " · ${it}K" } ?: ""),
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 11.sp,
                    )
                }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.size(48.dp))
            }

            Spacer(Modifier.height(20.dp))

            // ========== 封面 / 歌词（点击切换） ==========
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                if (showLyrics) {
                    AmllLyricView(
                        lyric = state.lyric,
                        positionMs = state.positionMs,
                        activeColor = Color.White,
                        inactiveColor = Color.White.copy(alpha = 0.55f),
                        contentPadding = PaddingValues(vertical = 80.dp),
                    )
                } else {
                    AsyncImage(
                        model = track?.coverUrl,
                        contentDescription = "专辑封面",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .aspectRatio(1f)
                            .clip(RoundedRectangle(20.dp, RoundedCornerStyle.Continuous))
                            .clickable { showLyrics = true },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // ========== 标题 / 歌手 ==========
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = track?.name.orEmpty().ifBlank { "未在播放" },
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = track?.artists.orEmpty(),
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showLyrics) {
                    GlassIconButton(
                        icon = ClipFlowIcons.Image,
                        contentDescription = "显示封面",
                        onClick = { showLyrics = false },
                    )
                } else {
                    GlassIconButton(
                        icon = ClipFlowIcons.FileText,
                        contentDescription = "显示歌词",
                        onClick = { showLyrics = true },
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // ========== 进度条 ==========
            PlayerProgress(
                positionMs = state.positionMs,
                durationMs = state.durationMs,
                onSeekFraction = player::seekToFraction,
            )

            Spacer(Modifier.height(6.dp))

            // ========== 控制区 ==========
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PlayerIconButton(
                    icon = ClipFlowIcons.Shuffle,
                    contentDescription = "随机播放",
                    active = state.shuffle,
                    onClick = player::toggleShuffle,
                )
                PlayerIconButton(
                    icon = ClipFlowIcons.Previous,
                    contentDescription = "上一首",
                    onClick = player::previous,
                )
                PlayPauseButton(
                    isPlaying = state.isPlaying,
                    isLoading = state.isLoading,
                    onClick = player::togglePlayPause,
                )
                PlayerIconButton(
                    icon = ClipFlowIcons.Next,
                    contentDescription = "下一首",
                    onClick = player::next,
                )
                PlayerIconButton(
                    icon = when (state.repeatMode) {
                        RepeatMode.ONE -> ClipFlowIcons.RepeatOne
                        else -> ClipFlowIcons.RepeatAll
                    },
                    contentDescription = when (state.repeatMode) {
                        RepeatMode.OFF -> "列表循环：关"
                        RepeatMode.ALL -> "列表循环"
                        RepeatMode.ONE -> "单曲循环"
                    },
                    active = state.repeatMode != RepeatMode.OFF,
                    onClick = player::cycleRepeatMode,
                )
            }

            Spacer(Modifier.height(14.dp))

            state.error?.let { message ->
                Text(
                    text = message,
                    color = Color(0xFFFF8A80),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun PlayerProgress(
    positionMs: Long,
    durationMs: Long,
    onSeekFraction: (Float) -> Unit,
) {
    // 拖动时用本地值，松手才 seek，避免拖动被播放进度回弹。
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val progress = if (dragging) {
        dragValue
    } else if (durationMs > 0) {
        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    val animated by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(120),
        label = "playerProgress",
    )

    Column {
        Slider(
            value = animated,
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                onSeekFraction(dragValue)
                dragging = false
            },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = formatDuration(if (dragging) (durationMs * dragValue).toLong() else positionMs),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 11.sp,
            )
            Text(
                text = "-" + formatDuration(
                    (durationMs - (if (dragging) (durationMs * dragValue).toLong() else positionMs))
                        .coerceAtLeast(0L)
                ),
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, isLoading: Boolean, onClick: () -> Unit) {
    LiquidButton(
        onClick = onClick,
        // 加载中也要能点：音源解析最长 45 秒，禁用会让用户无法取消一次卡住的加载。
        enabled = true,
        modifier = Modifier.size(72.dp),
        surfaceColor = Color.White.copy(alpha = 0.92f),
        contentPadding = PaddingValues(0.dp),
    ) {
        if (isLoading && !isPlaying) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                strokeWidth = 2.5.dp,
                color = Color.Black,
            )
        } else {
            Icon(
                imageVector = if (isPlaying) ClipFlowIcons.Pause else ClipFlowIcons.Play,
                contentDescription = if (isPlaying) "暂停" else "播放",
                tint = Color.Black,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

@Composable
private fun PlayerIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) NeteaseAccent else Color.White.copy(alpha = 0.82f),
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * 底部迷你播放条：贴在底栏上方，展示封面 / 标题 / 播放键 / 进度细线。
 * 点击进入全屏播放器。
 */
@Composable
fun MiniPlayerBar(
    state: PlayerUiState,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.current ?: return

    Box(modifier = modifier.fillMaxWidth()) {
        GlassCard(
            onClick = onExpand,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = track.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedRectangle(10.dp, RoundedCornerStyle.Continuous)),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = track.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.artists,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) ClipFlowIcons.Pause else ClipFlowIcons.Play,
                        contentDescription = if (state.isPlaying) "暂停" else "播放",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        // 底部进度细线，覆在玻璃卡片下沿。
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp)
                .fillMaxWidth(state.progress.coerceIn(0f, 1f))
                .height(2.dp)
                .background(NeteaseAccent),
        )
    }
}
