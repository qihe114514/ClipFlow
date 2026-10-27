package com.qihe.clipflow.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Test

class BottomBarOrderParsingTest {

    private val defaults = listOf("home", "video", "music")

    @Test
    fun nullOrBlankFallsBackToDefaults() {
        assertEquals(defaults, parseBottomBarOrder(null))
        assertEquals(defaults, parseBottomBarOrder("   "))
    }

    @Test
    fun malformedJsonFallsBackToDefaults() {
        assertEquals(defaults, parseBottomBarOrder("not-json"))
        assertEquals(defaults, parseBottomBarOrder("{\"route\":\"home\"}"))
        assertEquals(defaults, parseBottomBarOrder("[\"home\","))
    }

    @Test
    fun emptyArrayFallsBackToDefaults() {
        assertEquals(defaults, parseBottomBarOrder("[]"))
    }

    @Test
    fun validOrderIsPreserved() {
        assertEquals(
            listOf("music", "home", "video"),
            parseBottomBarOrder("[\"music\",\"home\",\"video\"]"),
        )
    }

    @Test
    fun duplicatesAndBlankEntriesAreRemoved() {
        assertEquals(
            listOf("home", "video"),
            parseBottomBarOrder("[\"home\",\" \",\"home\",\"video\"]"),
        )
    }

    @Test
    fun legacyPlatformKeysCollapseIntoTheUnifiedVideoEntry() {
        // 4.2.x 及更早版本把三个视频平台当作独立标签保存。
        assertEquals(
            listOf("home", "video", "music"),
            parseBottomBarOrder("[\"home\",\"douyin\",\"xiaohongshu\",\"bilibili\",\"music\"]"),
        )
    }

    @Test
    fun legacySinglePlatformKeyStillMapsToVideo() {
        assertEquals(listOf("video"), parseBottomBarOrder("[\"bilibili\"]"))
    }
}
