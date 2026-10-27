package com.qihe.clipflow.data.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * TTML 里英文/罗马音歌词用「纯空格文本节点」分隔单词：
 * `<span>Re</span> <span>So</span>`。
 * 之前对裸文本节点一律 trim，会把 "Re So" 粘成 "ReSo"。
 */
class TtmlWordSpacingTest {

    private fun wrap(body: String) = """
        <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
          <head><metadata><ttm:agent type="person" xml:id="v1"/></metadata></head>
          <body><div>$body</div></body>
        </tt>
    """.trimIndent()

    @Test
    fun spaceBetweenSpansIsPreserved() {
        val xml = wrap(
            """
            <p begin="00:01.000" end="00:05.000" ttm:agent="v1"><span begin="00:01.000" end="00:02.000">Re</span> <span begin="00:02.000" end="00:03.000">So</span> <span begin="00:03.000" end="00:04.000">La</span></p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        assertEquals("Re So La", doc.lines[0].text)
    }

    @Test
    fun indentationNewlinesDoNotLeakIntoLyrics() {
        val xml = wrap(
            """
            <p begin="00:01.000" end="00:03.000" ttm:agent="v1">
                <span begin="00:01.000" end="00:02.000">Hello</span>
                <span begin="00:02.000" end="00:03.000">world</span>
            </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        val text = doc.lines[0].text
        assertTrue("不应包含换行", !text.contains("\n"))
        assertTrue("不应有连续空格", !text.contains("  "))
        assertTrue(text.contains("Hello"))
        assertTrue(text.contains("world"))
    }

    @Test
    fun chineseLyricsHaveNoStraySpaces() {
        val xml = wrap(
            """
            <p begin="00:29.000" end="00:32.000" ttm:agent="v1">
                <span begin="00:29.231" end="00:29.692">故</span>
                <span begin="00:29.692" end="00:30.057">事</span>
                <span begin="00:30.057" end="00:32.723">的</span>
            </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        assertEquals("故事的", doc.lines[0].text)
    }

    @Test
    fun leadingAndTrailingSpacesAreDropped() {
        val xml = wrap(
            """
            <p begin="00:01.000" end="00:02.000" ttm:agent="v1"> <span begin="00:01.000" end="00:02.000">歌</span> </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        assertEquals("歌", doc.lines[0].text)
    }

    @Test
    fun mixedCjkAndLatinKeepsSingleSpace() {
        val xml = wrap(
            """
            <p begin="00:01.000" end="00:04.000" ttm:agent="v1"><span begin="00:01.000" end="00:02.000">我</span><span begin="00:02.000" end="00:03.000"> love</span><span begin="00:03.000" end="00:04.000"> 你</span></p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        // 中英混排时空格必须保留，但不出现双空格。
        val text = doc.lines[0].text
        assertTrue(text.contains("love"))
        assertTrue("不应出现连续空格", !text.contains("  "))
    }
}
