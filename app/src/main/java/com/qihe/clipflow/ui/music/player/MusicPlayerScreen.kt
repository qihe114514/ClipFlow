package com.qihe.clipflow.ui.music.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.qihe.clipflow.ui.components.GlassIconButton
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.music.lyric.LyricRenderMode
import com.qihe.clipflow.ui.music.lyric.MusicLyricView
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
 * 布局自上而下：收起按钮 / 大封面（或歌词）/ 标题与歌手 / 进度条 / 控制区。
 * 背景用同一张封面放大后高斯模糊铺底，营造 Apple Music 的沉浸感；
 * 点击封面切到歌词，点击歌词区右侧按钮切回封面。
 *
 * @param revealProgress 由展开动画驱动（0 → 1）：
 *   模糊背景从迷你条大小的圆角卡片扩展到整屏，封面同步淡入并放大到位。
 *   这就是「信息卡片的液态玻璃模糊扩散到全屏」的过渡。
 */
@Composable
fun MusicPlayerScreen(
    player: MusicPlayer,
    state: PlayerUiState,
    lyricMode: LyricRenderMode,
    onBack: () -> Unit,
    revealProgress: Float = 1f,
) {
    val reveal = revealProgress.coerceIn(0f, 1f)
    // 背景从 62% 缩放到 100%，圆角从 20dp 收到 0：视觉上就是卡片铺满屏幕。
    val backdropScale = 0.62f + 0.38f * reveal
    val backdropRadius = (20f * (1f - reveal)).dp
    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    val track = state.current

    Box(Modifier.fillMaxSize()) {
        // 背景：封面放大后高斯模糊，再叠深色渐变，保证白字可读。
        AsyncImage(
            model = track?.coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = backdropScale
                    scaleY = backdropScale
                }
                .clip(RoundedRectangle(backdropRadius, RoundedCornerStyle.Continuous))
                .blur(48.dp)
                .background(Color.Black),
        )
        // 深色遮罩随展开进度淡入：第一帧就铺满会让「卡片铺满屏幕」的观感消失，
        // 变成单纯的整屏淡入。
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = reveal }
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
            // ========== 顶部：收起 / 队列 ==========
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
                    Text("正在播放", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                    Text(
                        text = buildString {
                            append(
                                when {
                                    state.lyricLoading -> "歌词加载中"
                                    state.lyric.isEmpty -> "无歌词"
                                    else -> state.lyric.source.label
                                }
                            )
                            state.streamBitrateKbps?.let { append(" · ${it}K") }
                        },
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 11.sp,
                    )
                }
                Spacer(Modifier.weight(1f))
                GlassIconButton(
                    icon = ClipFlowIcons.Playlist,
                    contentDescription = "播放队列",
                    onClick = { showQueue = true },
                )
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
                    MusicLyricView(
                        lyric = state.lyric,
                        positionMs = state.positionMs,
                        mode = lyricMode,
                        contentPadding = PaddingValues(vertical = 80.dp),
                        activeColor = Color.White,
                        inactiveColor = Color.White.copy(alpha = 0.55f),
                        onSeekToLine = player::seekTo,
                    )
                } else {
                    AsyncImage(
                        model = track?.coverUrl,
                        contentDescription = "专辑封面",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .aspectRatio(1f)
                            .graphicsLayer {
                                // 封面比背景稍晚到位，形成「先铺底、再落位」的层次。
                                alpha = reveal
                                val coverScale = 0.72f + 0.28f * reveal
                                scaleX = coverScale
                                scaleY = coverScale
                            }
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
                GlassIconButton(
                    icon = if (showLyrics) ClipFlowIcons.Image else ClipFlowIcons.FileText,
                    contentDescription = if (showLyrics) "显示封面" else "显示歌词",
                    onClick = { showLyrics = !showLyrics },
                )
            }

            Spacer(Modifier.height(14.dp))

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

        // ========== 播放队列 ==========
        AnimatedVisibility(
            visible = showQueue,
            enter = slideInVertically(tween(280)) { it } + fadeIn(tween(180)),
            exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(160)),
        ) {
            QueueSheet(
                state = state,
                onPlayAt = player::playAt,
                onRemove = player::removeAt,
                onClearUpcoming = player::clearUpcoming,
                onDismiss = { showQueue = false },
            )
        }
    }
}

/** 队列面板：从底部推入的半屏列表。 */
@Composable
private fun QueueSheet(
    state: PlayerUiState,
    onPlayAt: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClearUpcoming: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
                .background(
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                    RoundedRectangle(24.dp, RoundedCornerStyle.Continuous),
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(ClipFlowIcons.Playlist, null, tint = NeteaseAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "播放队列 · ${state.queue.size} 首",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (state.queue.size > state.currentIndex + 1) {
                    LiquidButton(onClick = onClearUpcoming, height = 30.dp) {
                        Text("清空后续", style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                GlassIconButton(
                    icon = ClipFlowIcons.Close,
                    contentDescription = "关闭队列",
                    onClick = onDismiss,
                    size = 32.dp,
                )
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(state.queue, key = { _, track -> track.stableKey }) { index, track ->
                    val isCurrent = index == state.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedRectangle(12.dp, RoundedCornerStyle.Continuous))
                            .background(
                                if (isCurrent) NeteaseAccent.copy(alpha = 0.12f) else Color.Transparent
                            )
                            .clickable { onPlayAt(index) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = (index + 1).toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isCurrent) NeteaseAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(24.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = track.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) NeteaseAccent else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = track.artists,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        GlassIconButton(
                            icon = ClipFlowIcons.Close,
                            contentDescription = "从队列移除",
                            onClick = { onRemove(index) },
                            size = 30.dp,
                        )
                    }
                }
            }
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
        // 加载中也要能点：音源解析可能很久，禁用会让用户无法取消一次卡住的加载。
        enabled = true,
        modifier = Modifier.size(72.dp),
        surfaceColor = Color.White.copy(alpha = 0.92f),
        contentPadding = PaddingValues(0.dp),
    ) {
        if (isLoading && !isPlaying) {
            CircularProgressIndicator(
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
