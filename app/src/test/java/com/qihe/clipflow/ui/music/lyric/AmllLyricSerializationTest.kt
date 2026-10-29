package com.qihe.clipflow.ui.music.lyric

import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.preferences.LyricSettings
import com.qihe.clipflow.data.preferences.PlayerBackgroundMode
import com.qihe.clipflow.data.music.lyric.LyricLine
import com.qihe.clipflow.data.music.lyric.LyricWord
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmllLyricSerializationTest {
    @Test
    fun preservesOfficialWordTimelineAndTranslations() {
        val document = LyricDocument(listOf(LyricLine(
            startMs = 1000, endMs = 3000,
            words = listOf(LyricWord(1000, 1600, "hello "), LyricWord(1600, 3000, "世界")),
            translated = "你好", roman = "hello shi jie", isDuet = true,
        )))
        val line = JSONArray(document.toAmllJson()).getJSONObject(0)
        assertEquals(1000, line.getLong("startTime"))
        assertEquals("你好", line.getString("translatedLyric"))
        assertTrue(line.getBoolean("isDuet"))
        assertEquals("世界", line.getJSONArray("words").getJSONObject(1).getString("word"))
    }

    @Test
    fun sendsAllLyricAppearanceSettingsToTheOfficialRenderer() {
        val json = org.json.JSONObject(
            LyricSettings(blur = true, fontSizeSp = 36, fontWeight = 600, spring = false, scale = false, wordFadeWidth = 0.8f).toAmllJson(),
        )
        assertTrue(json.getBoolean("blur"))
        assertEquals(36, json.getInt("fontSize"))
        assertEquals(600, json.getInt("fontWeight"))
        assertEquals(false, json.getBoolean("spring"))
        assertEquals(false, json.getBoolean("scale"))
        assertEquals(0.8, json.getDouble("wordFadeWidth"), 0.001)
    }

    @Test
    fun defaultsEnableBlurAtTwentyFourAndCoverBackground() {
        assertTrue(LyricSettings.DEFAULT.blur)
        assertEquals(24, LyricSettings.DEFAULT.fontSizeSp)
        assertEquals(PlayerBackgroundMode.COVER_BLUR, PlayerBackgroundMode.fromPersisted(null))
        assertEquals(PlayerBackgroundMode.FLUID, PlayerBackgroundMode.fromPersisted("fluid"))
        assertEquals(PlayerBackgroundMode.COVER_BLUR, PlayerBackgroundMode.fromPersisted("invalid"))
    }

    @Test
    fun backgroundBridgeUsesOfficialFluidModeAndEscapesCover() {
        val json = org.json.JSONObject(backgroundJson(PlayerBackgroundMode.FLUID, "https://example.com/a\"b.jpg"))
        assertEquals("fluid", json.getString("mode"))
        assertEquals("https://example.com/a\"b.jpg", json.getString("album"))
    }

    @Test
    fun invalidLyricSettingsAreClampedBeforePersistence() {
        val settings = LyricSettings(fontSizeSp = 4, fontWeight = 100, wordFadeWidth = 9f).sanitized()
        assertEquals(20, settings.fontSizeSp)
        assertEquals(400, settings.fontWeight)
        assertEquals(1f, settings.wordFadeWidth)
    }
}
