package com.qihe.clipflow.ui.music.lyric

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.qihe.clipflow.data.music.lyric.LyricDocument

/**
 * 歌词视图统一入口：按 [mode] 在 AMLL 精细版与普通版之间切换。
 *
 * 两套视图的数据源、时间轴、滚动锚点完全一致，只有渲染开销不同，
 * 所以调用方不需要关心具体实现。
 */
@Composable
fun MusicLyricView(
    lyric: LyricDocument,
    positionMs: Long,
    mode: LyricRenderMode,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 28.dp, vertical = 120.dp),
    activeColor: Color = Color.White,
    inactiveColor: Color = Color.White.copy(alpha = 0.55f),
    duetColor: Color = activeColor,
    textAlign: TextAlign = TextAlign.Start,
    onSeekToLine: ((Long) -> Unit)? = null,
) {
    Box(modifier.fillMaxSize()) {
        when (mode) {
            LyricRenderMode.PLAIN -> PlainLyricView(
                lyric = lyric,
                positionMs = positionMs,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                textAlign = textAlign,
                onSeekToLine = onSeekToLine,
            )
            // AUTO 不应走到这里（调用方会先 resolve），退化成 AMLL 也符合「更好看」的预期。
            LyricRenderMode.AMLL, LyricRenderMode.AUTO -> AmllLyricView(
                lyric = lyric,
                positionMs = positionMs,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                duetColor = duetColor,
                textAlign = textAlign,
                onSeekToLine = onSeekToLine,
            )
        }
    }
}
