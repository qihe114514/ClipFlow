package com.qihe.clipflow.ui.music.lyric

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.player.PlayerUiState

@Composable
fun MusicLyricView(
    lyric: LyricDocument,
    positionMs: Long,
    playerState: PlayerUiState? = null,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 28.dp, vertical = 120.dp),
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.White.copy(alpha = 0.55f),
    duetColor: Color = activeColor,
    textAlign: TextAlign = TextAlign.Start,
    onSeekToLine: ((Long) -> Unit)? = null,
) {
    AmllLyricView(
        lyric = lyric,
        positionMs = positionMs,
        playerState = playerState,
        modifier = modifier.fillMaxSize(),
        inactiveColor = inactiveColor,
        onSeekToLine = onSeekToLine,
    )
}
