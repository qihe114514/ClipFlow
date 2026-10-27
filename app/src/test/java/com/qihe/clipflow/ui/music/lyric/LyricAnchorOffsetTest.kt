package com.qihe.clipflow.ui.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 当前行在视口中的目标位置。
 *
 * 滚动实现改成「先滚到目标行、读回真实 offset、再用 scrollBy 修正」的闭环，
 * 不再依赖对 Compose scrollOffset 正负号的假设（前两轮评审都在这里出错）。
 * 这里只钉住目标位置本身。
 */
class LyricAnchorOffsetTest {

    @Test
    fun targetIsAFifthOfTheViewport() {
        assertEquals(440, lyricAnchorTargetOffset(2000))
        assertEquals(220, lyricAnchorTargetOffset(1000))
    }

    @Test
    fun targetStaysInsideViewportForTallScreens() {
        val target = lyricAnchorTargetOffset(3000)

        assertTrue(target in 0..3000)
        assertEquals(660, target)
    }

    @Test
    fun zeroViewportReturnsZero() {
        assertEquals(0, lyricAnchorTargetOffset(0))
        assertEquals(0, lyricAnchorTargetOffset(-100))
    }

    @Test
    fun targetGrowsWithViewport() {
        assertTrue(lyricAnchorTargetOffset(3000) > lyricAnchorTargetOffset(1000))
    }
}
