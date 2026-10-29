package com.qihe.clipflow.ui.music.lyric

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.player.PlayerUiState
import com.qihe.clipflow.data.preferences.PlayerBackgroundMode

@Composable
fun MusicLyricView(
    lyric: LyricDocument,
    positionMs: Long,
    playerState: PlayerUiState? = null,
    isPlaying: Boolean = playerState?.isPlaying ?: true,
    lyricsVisible: Boolean = true,
    coverUrl: String? = null,
    backgroundMode: PlayerBackgroundMode = PlayerBackgroundMode.COVER_BLUR,
    modifier: Modifier = Modifier,
    inactiveColor: Color = Color.White.copy(alpha = 0.55f),
    onSeekToLine: ((Long) -> Unit)? = null,
    onBackgroundError: (() -> Unit)? = null,
) {
    AmllLyricView(
        lyric = lyric,
        positionMs = positionMs,
        playerState = playerState,
        lyricsVisible = lyricsVisible,
        coverUrl = coverUrl,
        backgroundMode = backgroundMode,
        modifier = modifier.fillMaxSize(),
        inactiveColor = inactiveColor,
        onSeekToLine = onSeekToLine,
        onBackgroundError = onBackgroundError,
    )
}
