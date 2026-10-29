package com.qihe.clipflow.ui.music.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import coil.compose.AsyncImage
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.qihe.clipflow.data.music.player.MusicPlayer
import com.qihe.clipflow.data.music.player.PlayerUiState
import com.qihe.clipflow.data.music.player.RepeatMode
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.data.preferences.PlayerBackgroundMode
import com.qihe.clipflow.ui.component.LiquidButton
import com.qihe.clipflow.ui.components.GlassIconButton
import com.qihe.clipflow.ui.icons.AnimatedIcon
import com.qihe.clipflow.ui.icons.AnimatedPlayPauseIcon
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.music.lyric.MusicLyricView
import com.qihe.clipflow.ui.theme.NeteaseAccent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    return String.format(java.util.Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

@Composable
fun MusicPlayerScreen(
    player: MusicPlayer,
    onBack: () -> Unit,
    onCoverBounds: (Rect) -> Unit = {},
    expansionProgress: () -> Float = { 1f },
    lyricsVisible: Boolean = false,
    onLyricsVisibilityChange: (Boolean) -> Unit = {},
    sharedCoverVisible: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var showQueue by remember { mutableStateOf(false) }
    val state by player.state.collectAsState()
    val context = LocalContext.current
    val preferences = remember { AppPreferences(context) }
    val backgroundMode by preferences.playerBackground.collectAsState(initial = PlayerBackgroundMode.COVER_BLUR)
    var effectiveBackground by remember { mutableStateOf(backgroundMode) }
    LaunchedEffect(backgroundMode, state.current?.coverUrl) { effectiveBackground = backgroundMode }
    val track = state.current
    val positionMs by player.playbackPosition.collectAsState()
    val durationMs = state.durationMs
    val expansion = expansionProgress()
    val fullContentAlpha = ((expansion - 0.55f) / 0.4f).coerceIn(0f, 1f)
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = playerRevealAlpha(expansion) }
                .background(Color.Black),
        ) {
            if (effectiveBackground == PlayerBackgroundMode.COVER_BLUR) {
                AsyncImage(
                    model = track?.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur(48.dp),
                )
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.30f), Color.Black.copy(alpha = 0.68f), Color.Black.copy(alpha = 0.90f)))
                )
            )
        }
        MusicLyricView(
            lyric = state.lyric,
            positionMs = positionMs,
            playerState = state,
            isPlaying = state.isPlaying,
            lyricsVisible = lyricsVisible,
            coverUrl = track?.coverUrl,
            backgroundMode = effectiveBackground,
            modifier = Modifier.fillMaxSize(),
            onSeekToLine = player::seekTo,
            onBackgroundError = { effectiveBackground = PlayerBackgroundMode.COVER_BLUR },
        )
        AnimatedVisibility(
            visible = !lyricsVisible,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
        ) {
        Column(
            Modifier
                .graphicsLayer { alpha = fullContentAlpha }
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(ClipFlowIcons.ChevronDown, "收起播放器", onBack)
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("正在播放", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                    Text(
                        buildString {
                            append(when {
                                state.lyricLoading -> "歌词加载中"
                                state.lyric.isEmpty -> "无歌词"
                                else -> state.lyric.source.label
                            })
                            state.streamBitrateKbps?.let { append(" · ${it}K") }
                        },
                        color = Color.White.copy(alpha = 0.45f), fontSize = 11.sp,
                    )
                }
                Spacer(Modifier.weight(1f))
                GlassIconButton(ClipFlowIcons.Playlist, "播放队列", onClick = { showQueue = true })
            }
            Spacer(Modifier.height(20.dp))
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                val coverAlpha by animateFloatAsState(if (lyricsVisible) 0f else 1f, tween(220), label = "coverExitAlpha")
                val coverScale by animateFloatAsState(if (lyricsVisible) 0.96f else 1f, tween(240), label = "coverExitScale")
                AsyncImage(
                    model = track?.coverUrl,
                    contentDescription = "专辑封面",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth(0.82f)
                        .aspectRatio(1f)
                        .graphicsLayer {
                            alpha = if (sharedCoverVisible) 0f else coverAlpha
                            scaleX = coverScale
                            scaleY = coverScale
                        }
                        .onGloballyPositioned { onCoverBounds(it.boundsInRoot()) }
                        .blur(if (lyricsVisible) 4.dp else 0.dp)
                        .clip(RoundedRectangle(20.dp, RoundedCornerStyle.Continuous))
                        .clickable { onLyricsVisibilityChange(true) },
                )
            }
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track?.name.orEmpty().ifBlank { "未在播放" }, color = Color.White, fontSize = 21.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(track?.artists.orEmpty(), color = Color.White.copy(alpha = 0.62f), fontSize = 15.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                GlassIconButton(
                    icon = if (lyricsVisible) ClipFlowIcons.Image else ClipFlowIcons.FileText,
                    contentDescription = if (lyricsVisible) "显示封面" else "显示歌词",
                    onClick = { onLyricsVisibilityChange(!lyricsVisible) },
                )
            }
            Spacer(Modifier.height(14.dp))
            PlayerProgress(positionMs, durationMs, player::seekToFraction)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                PlayerIconButton(ClipFlowIcons.Shuffle, "随机播放", state.shuffle, player::toggleShuffle)
                PlayerIconButton(ClipFlowIcons.Previous, "上一首", onClick = player::previous)
                PlayPauseButton(state.isPlaying, state.isLoading, player::togglePlayPause)
                PlayerIconButton(ClipFlowIcons.Next, "下一首", onClick = player::next)
                PlayerIconButton(
                    icon = if (state.repeatMode == RepeatMode.ONE) ClipFlowIcons.RepeatOne else ClipFlowIcons.RepeatAll,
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
            state.error?.let {
                Text(it, color = Color(0xFFFF8A80), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
        }

        BackHandler(enabled = showQueue) { showQueue = false }
        AnimatedVisibility(visible = showQueue, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                ) { showQueue = false },
            )
        }
        AnimatedVisibility(
            visible = showQueue,
            enter = slideInVertically(tween(280, easing = com.qihe.clipflow.ui.theme.ClipFlowMotion.ExitEasing)) { it },
            exit = slideOutVertically(tween(220, easing = com.qihe.clipflow.ui.theme.ClipFlowMotion.ExitEasing)) { it / 5 } + fadeOut(tween(160)),
        ) {
            QueueSheet(state, player::playAt, player::removeAt, player::clearUpcoming) { showQueue = false }
        }
    }
}

@Composable
private fun QueueSheet(
    state: PlayerUiState,
    onPlayAt: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClearUpcoming: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.72f)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.97f), RoundedRectangle(24.dp, RoundedCornerStyle.Continuous))
                .navigationBarsPadding().padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(ClipFlowIcons.Playlist, null, tint = NeteaseAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("播放队列 · ${state.queue.size} 首", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (state.queue.size > state.currentIndex + 1) {
                    LiquidButton(onClick = onClearUpcoming, height = 30.dp) { Text("清空后续", style = MaterialTheme.typography.labelSmall) }
                    Spacer(Modifier.width(8.dp))
                }
                GlassIconButton(ClipFlowIcons.Close, "关闭队列", onDismiss, size = 32.dp)
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(state.queue, key = { _, track -> track.stableKey }) { index, track ->
                    val isCurrent = index == state.currentIndex
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedRectangle(12.dp, RoundedCornerStyle.Continuous))
                            .background(if (isCurrent) NeteaseAccent.copy(alpha = 0.12f) else Color.Transparent)
                            .clickable { onPlayAt(index) }.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text((index + 1).toString(), style = MaterialTheme.typography.labelSmall,
                            color = if (isCurrent) NeteaseAccent else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(24.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.name, style = MaterialTheme.typography.bodyMedium, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) NeteaseAccent else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artists, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        GlassIconButton(ClipFlowIcons.Close, "从队列移除", { onRemove(index) }, size = 30.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerProgress(positionMs: Long, durationMs: Long, onSeekFraction: (Float) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val progress = if (dragging) dragValue else if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val animated by animateFloatAsState(progress, tween(100), label = "playerProgress")
    Column {
        Slider(animated, onValueChange = { dragging = true; dragValue = it }, onValueChangeFinished = {
            onSeekFraction(dragValue); dragging = false
        }, colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.28f)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatDuration(if (dragging) (durationMs * dragValue).toLong() else positionMs), color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
            Text("-" + formatDuration((durationMs - (if (dragging) (durationMs * dragValue).toLong() else positionMs)).coerceAtLeast(0)), color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
        }
    }
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, isLoading: Boolean, onClick: () -> Unit) {
    LiquidButton(onClick, enabled = true, modifier = Modifier.size(72.dp), surfaceColor = Color.White.copy(alpha = 0.92f), contentPadding = PaddingValues(0.dp)) {
        if (isLoading && !isPlaying) CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp, color = Color.Black)
        else AnimatedPlayPauseIcon(isPlaying, if (isPlaying) "暂停" else "播放", Modifier.size(30.dp), Color.Black)
    }
}

@Composable
private fun PlayerIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, contentDescription: String, active: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        AnimatedIcon(icon, contentDescription, Modifier.size(22.dp), if (active) NeteaseAccent else Color.White.copy(alpha = 0.82f), active)
    }
}
