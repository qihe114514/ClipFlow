package com.qihe.clipflow.data.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcLyricParserTest {

    @Test
    fun plainLrcProducesLineLevelDocument() {
        val lrc = """
            [ti:晴天]
            [ar:周杰伦]
            [00:00.00]词：周杰伦
            [00:28.95]故事的小黄花
            [00:32.38]从出生那年就飘着
        """.trimIndent()

        val doc = LrcLyricParser.parseLrc(lrc)

        assertEquals(3, doc.lines.size)
        assertEquals("故事的小黄花", doc.lines[1].text)
        assertEquals(28_950L, doc.lines[1].startMs)
        assertEquals(LyricSource.PLAIN_LRC, doc.source)
        assertTrue(!doc.isWordLevel)
    }

    @Test
    fun multiTimestampLineIsSplitIntoRepeatedLines() {
        val lrc = "[00:01.00][00:10.00]副歌"
        val doc = LrcLyricParser.parseLrc(lrc)

        assertEquals(2, doc.lines.size)
        assertEquals(listOf(1_000L, 10_000L), doc.lines.map { it.startMs })
    }

    @Test
    fun enhancedLrcProducesWordLevelLines() {
        val lrc = "[00:01.25]<00:01.25>我<00:01.44>不<00:01.62>难<00:01.80>过"
        val doc = LrcLyricParser.parseLrc(lrc)

        assertEquals(LyricSource.ENHANCED_LRC, doc.source)
        assertEquals(1, doc.lines.size)
        assertTrue(doc.isWordLevel)
        assertEquals("我不难过", doc.lines[0].text)
        assertEquals(4, doc.lines[0].words.size)
        assertEquals(1_250L, doc.lines[0].words[0].startMs)
        assertEquals(1_440L, doc.lines[0].words[1].startMs)
    }

    @Test
    fun inlineVerbatimLrcProducesWordLevelLines() {
        // LDDC 输出的 VERBATIMLRC 形态
        val lrc = "[00:00.491]词[00:00.528]：[00:00.565]Ayase"
        val doc = LrcLyricParser.parseLrc(lrc)

        assertEquals(LyricSource.ENHANCED_LRC, doc.source)
        assertTrue(doc.isWordLevel)
        assertEquals("词：Ayase", doc.lines[0].text)
    }

    @Test
    fun yrcParsesWordTimings() {
        val yrc = "[12034,300](12034,80,0)逐(12114,90,0)字(12204,130,0)歌"
        val doc = LrcLyricParser.parseYrc(yrc)

        assertEquals(LyricSource.NET_EASE_YRC, doc.source)
        assertEquals(1, doc.lines.size)
        assertEquals("逐字歌", doc.lines[0].text)
        assertEquals(3, doc.lines[0].words.size)
        assertEquals(12_034L, doc.lines[0].words[0].startMs)
        assertEquals(12_114L, doc.lines[0].words[1].startMs)
        assertEquals(12_114L + 90, doc.lines[0].words[1].endMs)
    }

    @Test
    fun offsetMetadataShiftsTimestamps() {
        // LRC 约定：显示时间 = 标签时间 - offset（offset 为负则整体延后）。
        val lrc = """
            [offset:-500]
            [00:01.00]第一句
        """.trimIndent()
        val doc = LrcLyricParser.parseLrc(lrc)

        assertEquals(1_500L, doc.lines[0].startMs)
    }

    @Test
    fun translationIsMergedWithinTolerance() {
        val main = LrcLyricParser.parseLrc("[00:10.00]hello")
        val merged = LrcLyricParser.mergeTranslation(
            main,
            """
            [00:10.20]你好
            [00:99.00]不匹配
            """.trimIndent(),
        )

        assertEquals("你好", merged.lines[0].translated)
    }

    @Test
    fun translationFurtherThanToleranceIsIgnored() {
        val main = LrcLyricParser.parseLrc("[00:10.00]hello")
        val merged = LrcLyricParser.mergeTranslation(main, "[00:12.00]你好")

        assertEquals("", merged.lines[0].translated)
    }

    @Test
    fun romanIsMergedIntoRomanField() {
        val main = LrcLyricParser.parseLrc("[00:10.00]夜に駆ける")
        val merged = LrcLyricParser.mergeRoman(main, "[00:10.00]yoru ni kakeru")

        assertEquals("yoru ni kakeru", merged.lines[0].roman)
        assertEquals("", merged.lines[0].translated)
    }

    @Test
    fun emptyOrMetaOnlyInputReturnsEmptyDocument() {
        assertTrue(LrcLyricParser.parseLrc("").isEmpty)
        assertTrue(LrcLyricParser.parseLrc("[ti:只有元数据]").isEmpty)
        assertTrue(LrcLyricParser.parseYrc("not a yrc").isEmpty)
    }

    @Test
    fun findLineIndexAtReturnsTheCurrentLine() {
        val lrc = """
            [00:01.00]A
            [00:05.00]B
            [00:09.00]C
        """.trimIndent()
        val doc = LrcLyricParser.parseLrc(lrc)

        assertEquals(-1, doc.findLineIndexAt(500))
        assertEquals(0, doc.findLineIndexAt(1_000))
        assertEquals(1, doc.findLineIndexAt(6_000))
        assertEquals(2, doc.findLineIndexAt(99_000))
    }
}
