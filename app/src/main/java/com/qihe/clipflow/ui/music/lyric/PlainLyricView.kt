package com.qihe.clipflow.ui.music.lyric

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.lyric.LyricLine
import com.qihe.clipflow.data.music.lyric.findLineIndexAt

/**
 * 普通歌词：只做「当前行高亮 + 平滑滚动」。
 *
 * 与 [AmllLyricView] 相比刻意省掉了逐字渐变、每行缩放与模糊——那些需要每帧重新
 * 测量整屏文字，在低端机上是明显的掉帧来源。这里的实现每帧只改一个索引，
 * 开销基本为零，作为低性能设备的兜底。
 */
@Composable
fun PlainLyricView(
    lyric: LyricDocument,
    positionMs: Long,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 28.dp, vertical = 120.dp),
    activeColor: Color = MaterialTheme.colorScheme.onSurface,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
    textAlign: TextAlign = TextAlign.Start,
    onSeekToLine: ((Long) -> Unit)? = null,
) {
    if (lyric.isEmpty) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("暂无歌词", style = MaterialTheme.typography.bodyMedium, color = inactiveColor)
        }
        return
    }

    val listState = rememberLazyListState()
    val activeIndex = remember(lyric, positionMs) { lyric.findLineIndexAt(positionMs) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }

    // 与 AMLL 版共用同一套闭环滚动：滚到目标行 → 读回真实 offset → scrollBy 修正。
    LaunchedEffect(activeIndex, viewportHeightPx) {
        if (activeIndex < 0 || viewportHeightPx <= 0) return@LaunchedEffect
        listState.animateScrollToItem(activeIndex)
        val itemOffset = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == activeIndex }
            ?.offset
            ?: return@LaunchedEffect
        val delta = itemOffset - lyricAnchorTargetOffset(viewportHeightPx)
        if (delta != 0) listState.scrollBy(delta.toFloat())
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportHeightPx = it.height },
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(
            items = lyric.lines,
            key = { index, line -> "$index-${line.startMs}" },
        ) { index, line ->
            PlainLyricLine(
                line = line,
                isActive = index == activeIndex,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                textAlign = textAlign,
                onClick = onSeekToLine?.let { seek -> { seek(line.startMs) } },
            )
        }
    }
}

@Composable
private fun PlainLyricLine(
    line: LyricLine,
    isActive: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    textAlign: TextAlign,
    onClick: (() -> Unit)?,
) {
    val alpha by animateFloatAsState(
        targetValue = if (isActive) 1f else 0.62f,
        animationSpec = tween(240),
        label = "plainLyricAlpha",
    )
    val fontSize = if (line.isBackground) 14.sp else if (isActive) 20.sp else 17.sp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            ),
    ) {
        Text(
            text = line.text.ifBlank { " " },
            style = TextStyle(
                fontSize = fontSize,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                lineHeight = (fontSize.value * 1.35f).sp,
            ),
            color = if (isActive) activeColor else inactiveColor.copy(alpha = inactiveColor.alpha * alpha),
            modifier = Modifier.fillMaxWidth(),
            textAlign = textAlign,
        )
        if (line.translated.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = line.translated,
                style = TextStyle(
                    fontSize = (fontSize.value * 0.7f).sp,
                    lineHeight = (fontSize.value * 0.95f).sp,
                ),
                color = inactiveColor.copy(alpha = if (isActive) 0.8f else 0.55f),
                modifier = Modifier.fillMaxWidth(),
                textAlign = textAlign,
            )
        }
    }
}
