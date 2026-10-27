package com.qihe.clipflow.ui.music.lyric

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.lyric.LyricLine
import com.qihe.clipflow.data.music.lyric.LyricWord
import com.qihe.clipflow.data.music.lyric.findLineIndexAt
import kotlin.math.abs

/**
 * Apple Music 风格逐字歌词（对齐 AMLL 的视觉规则）：
 *
 * - 当前行放大加粗，非当前行随距离递减字号、透明度，远处再加轻微模糊；
 * - 逐字进度用「字级遮罩」表现：每个字按自己的起止时间被实心覆盖，
 *   所以同一行里会出现「前面的字已亮、后面的字还暗」；
 * - 背景和声行以更小字号紧随其后；
 * - 翻译固定在主行下方，字号约为主行的 62%。
 *
 * 组件不做自己的时钟，完全由外部 [positionMs] 驱动：
 * 暂停时高亮冻结，拖动进度条时立即重算。
 */
@Composable
fun AmllLyricView(
    lyric: LyricDocument,
    positionMs: Long,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 28.dp, vertical = 140.dp),
    activeColor: Color = MaterialTheme.colorScheme.onSurface,
    inactiveColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
    textAlign: TextAlign = TextAlign.Start,
) {
    if (lyric.isEmpty) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "暂无歌词",
                style = MaterialTheme.typography.bodyMedium,
                color = inactiveColor,
            )
        }
        return
    }

    val listState = rememberLazyListState()
    val activeIndex = remember(lyric, positionMs) { lyric.findLineIndexAt(positionMs) }

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            runCatching {
                // 当前行顶到视口偏上位置，给后续歌词留出阅读空间。
                listState.animateScrollToItem(index = activeIndex, scrollOffset = -170)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(
            items = lyric.lines,
            key = { index, line -> "$index-${line.startMs}" },
        ) { index, line ->
            LyricLineRow(
                line = line,
                isActive = index == activeIndex,
                distance = if (activeIndex >= 0) abs(index - activeIndex) else 99,
                isPast = activeIndex >= 0 && index < activeIndex,
                positionMs = positionMs,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                textAlign = textAlign,
            )
        }
    }
}

@Composable
private fun LyricLineRow(
    line: LyricLine,
    isActive: Boolean,
    distance: Int,
    isPast: Boolean,
    positionMs: Long,
    activeColor: Color,
    inactiveColor: Color,
    textAlign: TextAlign,
) {
    val targetScale = when {
        isActive -> 1.0f
        distance == 1 -> 0.95f
        distance == 2 -> 0.90f
        else -> 0.86f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = if (isActive) 300 else 420),
        label = "lyricLineScale",
    )
    val alpha by animateFloatAsState(
        targetValue = when {
            isActive -> 1f
            distance == 1 -> 0.58f
            distance == 2 -> 0.36f
            else -> 0.22f
        },
        animationSpec = tween(durationMillis = 360),
        label = "lyricLineAlpha",
    )
    val blurRadius = if (distance >= 3) (distance.coerceAtMost(6) * 0.55f) else 0f

    val fontSize = when {
        line.isBackground -> 15.sp
        isActive -> 25.sp
        distance == 1 -> 21.sp
        else -> 18.sp
    }
    val horizontalAlignment = when (textAlign) {
        TextAlign.Center -> Alignment.CenterHorizontally
        TextAlign.End -> Alignment.End
        else -> Alignment.Start
    }
    val flowArrangement = when (textAlign) {
        TextAlign.Center -> Arrangement.Center
        TextAlign.End -> Arrangement.End
        else -> Arrangement.Start
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .then(if (blurRadius > 0f) Modifier.blur(blurRadius.dp) else Modifier)
            .padding(vertical = 6.dp),
        horizontalAlignment = horizontalAlignment,
    ) {
        KaraokeText(
            line = line,
            isActive = isActive,
            isPast = isPast,
            positionMs = positionMs,
            fontSize = fontSize,
            activeColor = activeColor,
            inactiveColor = inactiveColor,
            arrangement = flowArrangement,
        )
        if (line.translated.isNotBlank()) {
            Spacer(Modifier.height(if (isActive) 7.dp else 4.dp))
            Text(
                text = line.translated,
                style = TextStyle(
                    fontSize = (fontSize.value * 0.64f).sp,
                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                    lineHeight = (fontSize.value * 1.0f).sp,
                ),
                color = if (isActive) {
                    activeColor.copy(alpha = 0.80f)
                } else {
                    inactiveColor.copy(alpha = 0.78f)
                },
                modifier = Modifier.fillMaxWidth(),
                textAlign = textAlign,
            )
        }
    }
}

/**
 * 字级卡拉 OK：用一个 [Text] 承载整行、逐字构建 [AnnotatedString]。
 *
 * 之所以不把每个字拆成独立 Composable：拆开后中英文混排的字距、标点挤压、
 * 自动换行都会失真。这里给每个字一个带水平渐变 Brush 的 SpanStyle——
 * 已唱部分为实心色、未唱部分为底色，字内按时间比例过渡，
 * 视觉上就是 AMLL 那种「一个字一个字亮起来」的效果。
 */
@Composable
private fun KaraokeText(
    line: LyricLine,
    isActive: Boolean,
    isPast: Boolean,
    positionMs: Long,
    fontSize: TextUnit,
    activeColor: Color,
    inactiveColor: Color,
    arrangement: Arrangement.Horizontal,
) {
    val baseStyle = TextStyle(
        fontSize = fontSize,
        fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
        lineHeight = (fontSize.value * 1.28f).sp,
    )
    val textAlign = when (arrangement) {
        Arrangement.Center -> TextAlign.Center
        Arrangement.End -> TextAlign.End
        else -> TextAlign.Start
    }

    if (!isActive || !line.isWordLevel) {
        val color = if (isActive) {
            lerpColor(inactiveColor, activeColor, lineProgress(line, positionMs))
        } else {
            inactiveColor
        }
        Text(
            text = line.text.ifBlank { " " },
            style = baseStyle,
            color = color,
            modifier = Modifier.fillMaxWidth(),
            textAlign = textAlign,
        )
        return
    }

    val annotated = remember(line, positionMs) {
        buildAnnotatedString {
            line.words.forEach { word ->
                val span = (word.endMs - word.startMs).coerceAtLeast(1L)
                val ratio = ((positionMs - word.startMs).toFloat() / span).coerceIn(0f, 1f)
                withStyle(
                    SpanStyle(
                        brush = Brush.horizontalGradient(
                            0f to activeColor,
                            ratio.coerceAtLeast(0.0001f) to activeColor,
                            (ratio + 0.0001f).coerceAtMost(1f) to inactiveColor,
                            1f to inactiveColor,
                        )
                    )
                ) {
                    append(word.text)
                }
            }
        }
    }

    Text(
        text = annotated,
        style = baseStyle,
        modifier = Modifier.fillMaxWidth(),
        textAlign = textAlign,
    )
}

private fun lerpColor(start: Color, end: Color, fraction: Float): Color {
    val f = fraction.coerceIn(0f, 1f)
    return Color(
        red = start.red + (end.red - start.red) * f,
        green = start.green + (end.green - start.green) * f,
        blue = start.blue + (end.blue - start.blue) * f,
        alpha = start.alpha + (end.alpha - start.alpha) * f,
    )
}

/** 整行进度 0~1：逐字行按字累加，行级行按时间线性。 */
internal fun lineProgress(line: LyricLine, positionMs: Long): Float {
    val total = (line.endMs - line.startMs).coerceAtLeast(1L)
    if (!line.isWordLevel) {
        return ((positionMs - line.startMs).coerceIn(0L, total)).toFloat() / total
    }
    val charCount = line.text.length.coerceAtLeast(1)
    var sung = 0f
    for (word in line.words) {
        when {
            positionMs >= word.endMs -> sung += word.text.length
            positionMs > word.startMs -> {
                val span = (word.endMs - word.startMs).coerceAtLeast(1L)
                sung += word.text.length * ((positionMs - word.startMs).toFloat() / span)
            }
            else -> Unit
        }
    }
    return (sung / charCount).coerceIn(0f, 1f)
}
