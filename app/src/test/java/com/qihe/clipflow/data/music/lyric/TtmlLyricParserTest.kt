package com.qihe.clipflow.data.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtmlLyricParserTest {

    private fun ttml(body: String) = """
        <tt xmlns="http://www.w3.org/ns/ttml"
            xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
            xmlns:itunes="http://music.apple.com/lyric-ttml-internal">
          <head><metadata>
            <ttm:agent type="person" xml:id="v1"/>
            <ttm:agent type="other" xml:id="v2"/>
          </metadata></head>
          <body dur="04:25.541"><div begin="00:29.231" end="04:25.541">
            $body
          </div></body>
        </tt>
    """.trimIndent()

    @Test
    fun wordLevelSpansBecomeWords() {
        val xml = ttml(
            """
            <p begin="00:29.231" end="00:32.723" ttm:agent="v1" itunes:key="L1">
              <span begin="00:29.231" end="00:29.692">故</span>
              <span begin="00:29.692" end="00:30.057">事</span>
              <span begin="00:30.057" end="00:32.723">的</span>
            </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        assertEquals(LyricSource.TTML, doc.source)
        assertEquals(1, doc.lines.size)
        assertTrue(doc.isWordLevel)
        assertEquals("故事的", doc.lines[0].text)
        assertEquals(3, doc.lines[0].words.size)
        assertEquals(29_231L, doc.lines[0].words[0].startMs)
        assertEquals(29_692L, doc.lines[0].words[0].endMs)
    }

    @Test
    fun translationAndRomanAreAttachedToTheLine() {
        val xml = ttml(
            """
            <p begin="00:01.737" end="00:06.722" ttm:agent="v1">
              <span begin="00:01.737" end="00:02.175">沈</span>
              <span begin="00:02.175" end="00:06.722">む</span>
              <span ttm:role="x-translation" xml:lang="zh-CN">沉溺其中</span>
              <span ttm:role="x-roman">shi zu mu</span>
            </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        assertEquals(1, doc.lines.size)
        assertEquals("沉溺其中", doc.lines[0].translated)
        assertEquals("shi zu mu", doc.lines[0].roman)
        // 翻译/音译 span 不应被当成歌词字。
        assertEquals("沈む", doc.lines[0].text)
    }

    @Test
    fun backgroundHarmonyBecomesASeparateSmallerLine() {
        val xml = ttml(
            """
            <p begin="00:10.000" end="00:14.000" ttm:agent="v1">
              <span begin="00:10.000" end="00:14.000">主旋律</span>
              <span ttm:role="x-bg">
                <span begin="00:10.500" end="00:13.000">和声</span>
              </span>
            </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        assertEquals(2, doc.lines.size)
        assertEquals("主旋律", doc.lines[0].text)
        assertTrue(doc.lines[1].isBackground)
        assertEquals("和声", doc.lines[1].text)
    }

    @Test
    fun differentAgentIsTreatedAsDuet() {
        val xml = ttml(
            """
            <p begin="00:05.000" end="00:08.000" ttm:agent="v2">
              <span begin="00:05.000" end="00:08.000">第二个人唱</span>
            </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        assertTrue(doc.lines[0].isDuet)
    }

    @Test
    fun linesAreSortedByStartTime() {
        val xml = ttml(
            """
            <p begin="00:09.000" end="00:12.000" ttm:agent="v1">
              <span begin="00:09.000" end="00:12.000">第二句</span>
            </p>
            <p begin="00:01.000" end="00:04.000" ttm:agent="v1">
              <span begin="00:01.000" end="00:04.000">第一句</span>
            </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        assertEquals(listOf("第一句", "第二句"), doc.lines.map { it.text })
    }

    @Test
    fun malformedXmlReturnsEmptyDocument() {
        assertTrue(TtmlLyricParser.parse("<tt><body>未闭合").isEmpty)
        assertTrue(TtmlLyricParser.parse("").isEmpty)
        assertTrue(TtmlLyricParser.parse(null).isEmpty)
    }

    @Test
    fun timestampsSupportSecondMinuteAndHourForms() {
        assertEquals(29_231L, TtmlLyricParser.parseTimestamp("00:29.231"))
        assertEquals(3_723_500L, TtmlLyricParser.parseTimestamp("1:02:03.500"))
        assertEquals(1_500L, TtmlLyricParser.parseTimestamp("1.500"))
        assertNull(TtmlLyricParser.parseTimestamp(""))
    }

    @Test
    fun paragraphWithoutSpanFallsBackToItsOwnText() {
        val xml = ttml("""<p begin="00:02.000" end="00:05.000">整行没有 span</p>""")

        val doc = TtmlLyricParser.parse(xml)

        assertEquals("整行没有 span", doc.lines[0].text)
        assertEquals(2_000L, doc.lines[0].startMs)
    }
}
