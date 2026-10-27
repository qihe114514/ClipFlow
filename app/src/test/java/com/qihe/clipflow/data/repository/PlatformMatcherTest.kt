package com.qihe.clipflow.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformMatcherTest {

    @Test
    fun douyinLinksAreDetected() {
        assertEquals(
            SupportedPlatform.DOUYIN,
            PlatformMatcher.detect("https://v.douyin.com/abc123/"),
        )
        assertEquals(
            SupportedPlatform.DOUYIN,
            PlatformMatcher.detect("看看这个 https://www.iesdouyin.com/share/video/1"),
        )
    }

    @Test
    fun xiaohongshuLinksAreDetected() {
        assertEquals(
            SupportedPlatform.XIAOHONGSHU,
            PlatformMatcher.detect("https://xhslink.com/a/bcd"),
        )
        assertEquals(
            SupportedPlatform.XIAOHONGSHU,
            PlatformMatcher.detect("https://www.xiaohongshu.com/discovery/item/1"),
        )
    }

    @Test
    fun bilibiliLinksAreDetected() {
        assertEquals(
            SupportedPlatform.BILIBILI,
            PlatformMatcher.detect("https://b23.tv/abcd"),
        )
        assertEquals(
            SupportedPlatform.BILIBILI,
            PlatformMatcher.detect("https://www.bilibili.com/video/BV1xx411c7mD"),
        )
    }

    @Test
    fun unicodeAndMixedCaseLinksStillMatch() {
        assertEquals(
            SupportedPlatform.DOUYIN,
            PlatformMatcher.detect("【抖音】https://V.DOUYIN.COM/AbC/"),
        )
    }

    @Test
    fun unknownOrBlankInputReturnsNull() {
        assertNull(PlatformMatcher.detect(null))
        assertNull(PlatformMatcher.detect("   "))
        assertNull(PlatformMatcher.detect("https://example.com/video/1"))
        assertNull(PlatformMatcher.detect("这是一段普通文字"))
        assertFalse(PlatformMatcher.supports("https://example.com"))
        assertTrue(PlatformMatcher.supports("https://b23.tv/x"))
    }

    @Test
    fun shortDomainsWinOverGenericSubstrings() {
        // 分享文案里同时出现多个域名时，按短链域名优先的顺序判定。
        assertEquals(
            SupportedPlatform.XIAOHONGSHU,
            PlatformMatcher.detect("xiaohongshu.com 和 douyin.com 都在文本里"),
        )
    }
}
