package com.qihe.clipflow.ui.music.lyric

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.lyric.LyricLine
import com.qihe.clipflow.data.music.lyric.findLineIndexAt
import kotlin.math.abs

/**
 * Apple Music 风格逐字歌词（对齐 AMLL 的视觉规则）。
 *
 * 视觉规则：
 * - 当前行放大加粗，非当前行按距离递减字号与透明度，更远再加轻微模糊；
 * - 当前行用「字级渐变」表现进度：已唱的字实心，正在唱的字按字内比例过渡，
 *   未唱的字保持低透明度；对唱行使用不同的强调色；
 * - 翻译与音译挂在主行下方，以更小字号显示；
 * - 背景和声行以更小字号紧随其后。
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
    duetColor: Color = activeColor,
    textAlign: TextAlign = TextAlign.Start,
    onSeekToLine: ((Long) -> Unit)? = null,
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
    var viewportHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeIndex, viewportHeightPx) {
        if (activeIndex < 0 || viewportHeightPx <= 0) return@LaunchedEffect
        // 闭环校正，而不是猜 scrollOffset 的正负号：
        // 1) 先滚到目标行（偏移 0）；
        // 2) 读回它的真实位置（LazyListItemInfo.offset 相对视口顶部）；
        // 3) 算出与目标位置的差，用 scrollBy 修正一次。
        //
        // 这样无论 Compose 的 offset 语义怎么变，结果都会收敛到目标位置。
        listState.animateScrollToItem(activeIndex)
        val itemOffset = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == activeIndex }
            ?.offset
            ?: return@LaunchedEffect
        val targetOffset = lyricAnchorTargetOffset(viewportHeightPx)
        val delta = itemOffset - targetOffset
        if (delta != 0) {
            listState.scrollBy(delta.toFloat())
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportHeightPx = it.height },
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(
            items = lyric.lines,
            key = { index, line -> "$index-${line.startMs}" },
        ) { index, line ->
            // AMLL 的间奏指示：与上一行间隔超过 5 秒时，中间留一行三点，
            // 让用户知道这里是一段间奏而不是歌词丢失。
            val previous = lyric.lines.getOrNull(index - 1)
            if (previous != null && line.startMs - previous.endMs >= INTERLUDE_GAP_MS) {
                InterludeDots(
                    active = positionMs >= previous.endMs && positionMs < line.startMs,
                    color = inactiveColor,
                )
            }
            LyricLineRow(
                line = line,
                isActive = index == activeIndex,
                distance = if (activeIndex >= 0) abs(index - activeIndex) else 99,
                positionMs = positionMs,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                duetColor = duetColor,
                textAlign = textAlign,
                onClick = onSeekToLine?.let { seek -> { seek(line.startMs) } },
            )
        }
    }
}

/** 当前行在视口中的目标高度比例。 */
private const val LYRIC_ANCHOR_FRACTION = 0.22f

/** 行间静默超过这个时长就认为是一段间奏，插入三点指示。 */
private const val INTERLUDE_GAP_MS = 5_000L

/**
 * 间奏指示（AMLL 的 interlude dots）。
 *
 * 只在播放头落在这段静默里时高亮，其余时间保持低透明度，
 * 避免整屏都是点点。
 */
@Composable
private fun InterludeDots(active: Boolean, color: Color) {
    val alpha by animateFloatAsState(
        targetValue = if (active) 0.85f else 0.25f,
        animationSpec = tween(300),
        label = "interludeAlpha",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        repeat(3) { index ->
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(if (index == 1) 7.dp else 5.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(color.copy(alpha = alpha)),
            )
        }
    }
}

/**
 * 当前行顶部应当在视口中的像素位置。
 *
 * 滚动本身用「读回真实位置再修正」的闭环方式实现，所以这里只需要一个
 * 与 Compose 内部 offset 语义无关的目标值。
 */
internal fun lyricAnchorTargetOffset(viewportHeightPx: Int): Int {
    if (viewportHeightPx <= 0) return 0
    return (viewportHeightPx * LYRIC_ANCHOR_FRACTION).toInt()
}

@Composable
private fun LyricLineRow(
    line: LyricLine,
    isActive: Boolean,
    distance: Int,
    positionMs: Long,
    activeColor: Color,
    inactiveColor: Color,
    duetColor: Color,
    textAlign: TextAlign,
    onClick: (() -> Unit)? = null,
) {
    val scale by animateFloatAsState(
        targetValue = when {
            isActive -> 1.0f
            distance == 1 -> 0.95f
            distance == 2 -> 0.90f
            else -> 0.86f
        },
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
    val emphasis = if (line.isDuet) duetColor else activeColor
    // AMLL 规范：背景和声行比主行小一号并缩进，视觉上从属于上一行。
    val backgroundIndent = if (line.isBackground) 14.dp else 0.dp
    val horizontalAlignment = when (textAlign) {
        TextAlign.Center -> Alignment.CenterHorizontally
        TextAlign.End -> Alignment.End
        else -> Alignment.Start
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
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(
                start = backgroundIndent,
                top = if (line.isBackground) 2.dp else 6.dp,
                bottom = if (line.isBackground) 2.dp else 6.dp,
            ),
        horizontalAlignment = horizontalAlignment,
    ) {
        KaraokeText(
            line = line,
            isActive = isActive,
            positionMs = positionMs,
            fontSize = fontSize,
            activeColor = emphasis,
            inactiveColor = inactiveColor,
            textAlign = textAlign,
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
                    emphasis.copy(alpha = 0.80f)
                } else {
                    inactiveColor.copy(alpha = 0.78f)
                },
                modifier = Modifier.fillMaxWidth(),
                textAlign = textAlign,
            )
        }
        if (line.roman.isNotBlank()) {
            Spacer(Modifier.height(if (isActive) 4.dp else 2.dp))
            Text(
                text = line.roman,
                style = TextStyle(
                    fontSize = (fontSize.value * 0.52f).sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = (fontSize.value * 0.85f).sp,
                ),
                color = if (isActive) {
                    emphasis.copy(alpha = 0.55f)
                } else {
                    inactiveColor.copy(alpha = 0.5f)
                },
                modifier = Modifier.fillMaxWidth(),
                textAlign = textAlign,
            )
        }
    }
}

/**
 * 字级卡拉 OK。
 *
 * 关键点：Compose 中 SpanStyle 的 brush 是铺满**整段 paragraph**、而不是 span 自身的宽度。
 * 因此不能给每个字各算一个 [0,1] 渐变——那样越靠后的字越晚才亮，还会闪。
 * 这里的做法：
 *
 * 1. 用 [rememberTextMeasurer] 量出每个字在该字号下的像素宽度；
 * 2. 整行只用一个水平渐变，stop 位置按「字在整行中的归一化坐标」计算；
 * 3. 只有确实需要换行的超长行才退回整行线性渐变。
 */
@Composable
private fun KaraokeText(
    line: LyricLine,
    isActive: Boolean,
    positionMs: Long,
    fontSize: TextUnit,
    activeColor: Color,
    inactiveColor: Color,
    textAlign: TextAlign,
) {
    val baseStyle = TextStyle(
        fontSize = fontSize,
        fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
        lineHeight = (fontSize.value * 1.28f).sp,
    )

    if (!isActive || !line.isWordLevel) {
        Text(
            text = line.text.ifBlank { " " },
            style = baseStyle,
            color = if (isActive) {
                lerpColor(inactiveColor, activeColor, lineProgress(line, positionMs))
            } else {
                inactiveColor
            },
            modifier = Modifier.fillMaxWidth(),
            textAlign = textAlign,
        )
        return
    }

    val measurer = rememberTextMeasurer()
    // 字号与文本不变时只量一次。
    val layout = remember(line, fontSize) {
        val widths = line.words.map { word ->
            measurer.measure(word.text.ifEmpty { " " }, baseStyle).size.width.toFloat()
        }
        WordLayout(widths = widths, totalWidth = widths.sum().coerceAtLeast(1f))
    }

    val stops = remember(line, positionMs, layout, activeColor, inactiveColor) {
        buildWordGradientStops(
            line = line,
            layout = layout,
            positionMs = positionMs,
            activeColor = activeColor,
            inactiveColor = inactiveColor,
        )
    }

    val annotated = remember(line, stops) {
        buildAnnotatedString {
            withStyle(
                SpanStyle(
                    brush = Brush.horizontalGradient(
                        *stops.stops.toTypedArray(),
                    )
                )
            ) {
                append(line.text)
            }
        }
    }

    // 逐字渐变只在「单行不换行」时成立：一旦文本折行，brush 会在每个视觉行
    // 从 x=0 重新铺开，按整行宽度算出的 stop 就会错位。
    // 因此先量一次整行，超宽就退回整行线性渐变 + 单色高亮。
    //
    // 可用宽度 = 屏幕宽 - 播放器左右各 24dp 内边距 - 4dp 安全余量。
    // 少减会把手势/三键导航差异下的临界行误判成单行，导致渐变错位。
    val availableWidth = with(LocalDensity.current) {
        (LocalConfiguration.current.screenWidthDp.dp - 52.dp).toPx()
    }
    val singleLine = layout.totalWidth <= availableWidth

    if (singleLine) {
        Text(
            text = annotated,
            style = baseStyle,
            modifier = Modifier.wrapContentWidth(),
            textAlign = textAlign,
        )
    } else {
        Text(
            text = line.text.ifBlank { " " },
            style = baseStyle,
            color = lerpColor(inactiveColor, activeColor, lineProgress(line, positionMs)),
            modifier = Modifier.wrapContentWidth(),
            textAlign = textAlign,
        )
    }
}

internal data class WordLayout(val widths: List<Float>, val totalWidth: Float)

internal data class GradientStops(val stops: List<Pair<Float, Color>>)

/**
 * 把「每个字已唱到第几成」翻译成横跨整行的颜色 stop。
 * 坐标系是整行文本的归一化宽度 [0,1]，与 brush 的绘制空间一致。
 */
internal fun buildWordGradientStops(
    line: LyricLine,
    layout: WordLayout,
    positionMs: Long,
    activeColor: Color,
    inactiveColor: Color,
): GradientStops {
    val stops = mutableListOf<Pair<Float, Color>>()
    var cursorPx = 0f
    line.words.forEachIndexed { index, word ->
        val width = layout.widths.getOrElse(index) { 0f }
        if (width <= 0f) return@forEachIndexed
        val startFraction = (cursorPx / layout.totalWidth).coerceIn(0f, 1f)
        val endFraction = ((cursorPx + width) / layout.totalWidth).coerceIn(0f, 1f)
        val span = (word.endMs - word.startMs).coerceAtLeast(1L)
        val ratio = ((positionMs - word.startMs).toFloat() / span).coerceIn(0f, 1f)
        val sweep = (startFraction + (endFraction - startFraction) * ratio)
            .coerceIn(startFraction, endFraction)

        when {
            ratio <= 0f -> {
                stops += startFraction to inactiveColor
                stops += endFraction to inactiveColor
            }
            ratio >= 1f -> {
                stops += startFraction to activeColor
                stops += endFraction to activeColor
            }
            else -> {
                stops += startFraction to activeColor
                // sweep 两侧都要落点，渐变才会在此处硬切而不是整段过渡。
                stops += sweep to activeColor
                stops += sweep to inactiveColor
                stops += endFraction to inactiveColor
            }
        }
        cursorPx += width
    }
    if (stops.isEmpty()) {
        return GradientStops(listOf(0f to inactiveColor, 1f to inactiveColor))
    }
    // stop 位置必须单调不减，否则 Skia 会丢弃乱序 stop。
    var last = 0f
    val monotonic = stops.map { (position, color) ->
        val clamped = position.coerceAtLeast(last).coerceIn(0f, 1f)
        last = clamped
        clamped to color
    }
    return GradientStops(monotonic)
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
