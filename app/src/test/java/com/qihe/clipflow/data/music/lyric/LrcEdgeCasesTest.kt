package com.qihe.clipflow.data.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** LRC 解析的边界情况：这些写法在真实歌词里都能见到。 */
class LrcEdgeCasesTest {

    @Test
    fun timestampWithoutFractionIsAccepted() {
        // `[01:23]歌词` 是合法 LRC，之前会被整行丢弃。
        val doc = LrcLyricParser.parseLrc("[01:23]整秒时间戳")

        assertEquals(1, doc.lines.size)
        assertEquals("整秒时间戳", doc.lines[0].text)
        assertEquals(83_000L, doc.lines[0].startMs)
    }

    @Test
    fun singleDigitFractionMeansHundredsOfMilliseconds() {
        val doc = LrcLyricParser.parseLrc("[00:01.5]半秒")

        assertEquals(1_500L, doc.lines[0].startMs)
    }

    @Test
    fun twoDigitFractionMeansTensOfMilliseconds() {
        val doc = LrcLyricParser.parseLrc("[00:01.25]四分之一秒")

        assertEquals(1_250L, doc.lines[0].startMs)
    }

    @Test
    fun useridInQueryIsNotMistakenForSongId() {
        // 这类链接里 userid 出现在 id 之前，用 `id=` 匹配会取到错误值。
        val link = com.qihe.clipflow.data.music.MusicLinkParser.parse(
            "https://music.163.com/song?userid=123456&id=186016"
        )

        assertEquals(com.qihe.clipflow.data.music.MusicLink.Song(186016), link)
    }

    @Test
    fun a2TagsWithWholeSecondTimestampsAreParsed() {
        val doc = LrcLyricParser.parseLrc("[00:01]<00:01>我<00:02>们")

        assertTrue(doc.isWordLevel)
        assertEquals("我们", doc.lines[0].text)
        assertEquals(1_000L, doc.lines[0].words[0].startMs)
        assertEquals(2_000L, doc.lines[0].words[1].startMs)
    }
}
