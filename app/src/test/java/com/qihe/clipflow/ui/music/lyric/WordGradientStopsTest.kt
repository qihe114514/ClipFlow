package com.qihe.clipflow.ui.music.lyric

import androidx.compose.ui.graphics.Color
import com.qihe.clipflow.data.music.lyric.LyricLine
import com.qihe.clipflow.data.music.lyric.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 逐字渐变的核心约束：stop 位置必须落在整行归一化坐标上、且单调不减。
 *
 * 这是之前最容易写错的地方——Compose 的 span brush 铺满整段 paragraph，
 * 如果按「每字 0~1」算就会让后面的字亮得越来越晚。
 */
class WordGradientStopsTest {

    private val active = Color.White
    private val inactive = Color.Gray

    private fun line(vararg words: LyricWord) = LyricLine(
        startMs = words.first().startMs,
        endMs = words.last().endMs,
        words = words.toList(),
    )

    private fun layout(vararg widths: Float) = WordLayout(widths.toList(), widths.sum())

    @Test
    fun allWordsUnsungProducesInactiveStops() {
        val stops = buildWordGradientStops(
            line = line(LyricWord(0, 1_000, "ab"), LyricWord(1_000, 2_000, "cd")),
            layout = layout(10f, 10f),
            positionMs = 0,
            activeColor = active,
            inactiveColor = inactive,
        ).stops

        assertTrue(stops.all { it.second == inactive })
        assertEquals(0f, stops.first().first, 0.0001f)
        assertEquals(1f, stops.last().first, 0.0001f)
    }

    @Test
    fun allWordsSungProducesActiveStops() {
        val stops = buildWordGradientStops(
            line = line(LyricWord(0, 1_000, "ab"), LyricWord(1_000, 2_000, "cd")),
            layout = layout(10f, 10f),
            positionMs = 5_000,
            activeColor = active,
            inactiveColor = inactive,
        ).stops

        assertTrue(stops.all { it.second == active })
    }

    @Test
    fun firstWordSungSplitsAtItsShareOfTheLine() {
        // 两个字等宽：第一个字唱完时，分界线在整行的 50%。
        val stops = buildWordGradientStops(
            line = line(LyricWord(0, 1_000, "ab"), LyricWord(1_000, 2_000, "cd")),
            layout = layout(10f, 10f),
            positionMs = 1_000,
            activeColor = active,
            inactiveColor = inactive,
        ).stops

        val activeEnd = stops.takeWhile { it.second == active }.last().first
        assertEquals(0.5f, activeEnd, 0.0001f)
    }

    @Test
    fun halfSungFirstWordSplitsAtQuarterOfTheLine() {
        val stops = buildWordGradientStops(
            line = line(LyricWord(0, 1_000, "ab"), LyricWord(1_000, 2_000, "cd")),
            layout = layout(10f, 10f),
            positionMs = 500,
            activeColor = active,
            inactiveColor = inactive,
        ).stops

        val activeEnd = stops.takeWhile { it.second == active }.last().first
        assertEquals(0.25f, activeEnd, 0.0001f)
    }

    @Test
    fun laterWordUsesItsAbsolutePositionNotZeroBasedRatio() {
        // 三字等宽、只有最后一个在唱：分界应落在 2/3 ~ 1 之间，而不是 0~1。
        val stops = buildWordGradientStops(
            line = line(
                LyricWord(0, 1_000, "a"),
                LyricWord(1_000, 2_000, "b"),
                LyricWord(2_000, 3_000, "c"),
            ),
            layout = layout(10f, 10f, 10f),
            positionMs = 2_000,
            activeColor = active,
            inactiveColor = inactive,
        ).stops

        val activeEnd = stops.takeWhile { it.second == active }.last().first
        assertEquals(2f / 3f, activeEnd, 0.0001f)
    }

    @Test
    fun stopsAreMonotonicAndWithinUnitRange() {
        val stops = buildWordGradientStops(
            line = line(
                LyricWord(0, 500, "一"),
                LyricWord(500, 1_000, "二"),
                LyricWord(1_000, 1_500, "三"),
            ),
            layout = layout(7f, 5f, 9f),
            positionMs = 900,
            activeColor = active,
            inactiveColor = inactive,
        ).stops

        var last = -1f
        stops.forEach { (position, _) ->
            assertTrue("stop $position must be >= $last", position >= last)
            assertTrue("stop $position must be within [0,1]", position in 0f..1f)
            last = position
        }
    }

    @Test
    fun zeroWidthLayoutFallsBackToInactive() {
        val stops = buildWordGradientStops(
            line = line(LyricWord(0, 1_000, "a")),
            layout = WordLayout(listOf(0f), 1f),
            positionMs = 500,
            activeColor = active,
            inactiveColor = inactive,
        ).stops

        assertTrue(stops.all { it.second == inactive })
    }
}
