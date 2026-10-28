package com.qihe.clipflow.ui.music.lyric

import com.qihe.clipflow.data.music.lyric.LyricDocument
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
}
