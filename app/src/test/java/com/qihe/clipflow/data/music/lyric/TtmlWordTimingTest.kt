package com.qihe.clipflow.data.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 空格不是「演唱内容」，不应该占用时间轴。
 *
 * 之前的实现把空格节点的结束时间设成整行结束，合并后第一个词的时长被拉到整行，
 * 逐字高亮会从行首一直线性推进到行尾，后面的字永远到不了完全高亮。
 */
class TtmlWordTimingTest {

    private fun wrap(body: String) = """
        <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
          <head><metadata><ttm:agent type="person" xml:id="v1"/></metadata></head>
          <body><div>$body</div></body>
        </tt>
    """.trimIndent()

    private fun parseWords(): List<LyricWord> {
        val xml = wrap(
            """
            <p begin="00:01.000" end="00:04.000" ttm:agent="v1"><span begin="00:01.000" end="00:02.000">Re</span> <span begin="00:02.000" end="00:03.000">So</span> <span begin="00:03.000" end="00:04.000">La</span></p>
            """
        )
        return TtmlLyricParser.parse(xml).lines[0].words
    }

    @Test
    fun spaceDoesNotExtendPreviousWordToEndOfLine() {
        val words = parseWords()

        // 三个词 + 两个并入前词的空格，前两个词仍应各自只占 1 秒。
        val re = words.first { it.text.trim() == "Re" }
        assertEquals(1_000L, re.startMs)
        assertEquals(2_000L, re.endMs)

        val so = words.first { it.text.trim() == "So" }
        assertEquals(2_000L, so.startMs)
        assertEquals(3_000L, so.endMs)
    }

    @Test
    fun lastWordStillEndsAtLineEnd() {
        val words = parseWords()
        val la = words.first { it.text.trim() == "La" }

        assertEquals(3_000L, la.startMs)
        assertEquals(4_000L, la.endMs)
    }

    @Test
    fun joinedTextKeepsSingleSpaces() {
        val words = parseWords()
        assertEquals("Re So La", words.joinToString("") { it.text })
    }

    @Test
    fun wordTimingsAreMonotonic() {
        val words = parseWords()
        var lastStart = -1L
        words.forEach { word ->
            assertTrue("word start must not go backwards", word.startMs >= lastStart)
            lastStart = word.startMs
            assertTrue("word end must be >= start", word.endMs >= word.startMs)
        }
    }
}
