package com.qihe.clipflow.ui.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 滚动锚点的符号在前两轮评审里都写反过，这里用公式把它钉住。
 *
 * 语义：不滚动时当前行顶部在 contentPadding.top；scrollOffset 为正表示继续往上推。
 * 所以 顶部位置 = contentTop - scrollOffset，要让它等于 0.22 * 视口高。
 */
class LyricAnchorOffsetTest {

    private val viewport = 2000

    @Test
    fun offsetIsNegativeWhenContentPaddingIsSmall() {
        // 播放器里 contentPadding 只有 80dp 左右，远小于 22% 视口：
        // 必须传负偏移（把行往下推），否则会被推到视口顶部之外。
        val offset = lyricAnchorScrollOffset(contentTopPx = 200f, viewportHeightPx = viewport)

        assertTrue("offset 应为负值，实际 $offset", offset < 0)
    }

    @Test
    fun resultingTopPositionMatchesTargetFraction() {
        val contentTop = 200f
        val offset = lyricAnchorScrollOffset(contentTop, viewport)
        val resultingTop = contentTop - offset

        // 允许 1px 的取整误差。
        assertEquals(viewport * 0.22f, resultingTop, 1.5f)
    }

    @Test
    fun largeContentPaddingCanProducePositiveOffset() {
        // 歌词页 contentPadding 140dp，在矮屏上可能大于 22% 视口，此时需要正偏移。
        val offset = lyricAnchorScrollOffset(contentTopPx = 900f, viewportHeightPx = 2000)
        val resultingTop = 900f - offset

        assertEquals(440f, resultingTop, 1.5f)
        assertTrue(offset > 0)
    }

    @Test
    fun zeroViewportReturnsZeroToAvoidDivisionByNothing() {
        assertEquals(0, lyricAnchorScrollOffset(contentTopPx = 100f, viewportHeightPx = 0))
    }

    @Test
    fun largerViewportPushesFurtherUp() {
        val small = lyricAnchorScrollOffset(200f, 1000)
        val large = lyricAnchorScrollOffset(200f, 3000)

        assertTrue("视口越高，需要往上推得越多", large < small)
    }
}
