package com.qihe.clipflow.data.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** <p> 里裸文本节点与 span 混排时的处理。 */
class TtmlMixedTextTest {

    private fun wrap(body: String) = """
        <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
          <head><metadata><ttm:agent type="person" xml:id="v1"/></metadata></head>
          <body><div>$body</div></body>
        </tt>
    """.trimIndent()

    @Test
    fun bareTextNodeIsKeptAndTrimmed() {
        // 缩进换行不应进入歌词文本。
        val xml = wrap(
            """
            <p begin="00:01.000" end="00:04.000">
              <span begin="00:01.000" end="00:02.000">前</span>
              中间裸文本
              <span begin="00:03.000" end="00:04.000">后</span>
            </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        assertEquals(1, doc.lines.size)
        val text = doc.lines[0].text
        assertTrue("裸文本必须保留", text.contains("中间裸文本"))
        assertTrue("前后 span 必须保留", text.contains("前") && text.contains("后"))
        assertTrue("不应包含缩进空白", !text.contains("\n"))
    }

    @Test
    fun whitespaceOnlyTextNodesAreIgnored() {
        val xml = wrap(
            """
            <p begin="00:01.000" end="00:02.000">
              <span begin="00:01.000" end="00:02.000">只有 span</span>
            </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        assertEquals(1, doc.lines.size)
        assertEquals("只有 span", doc.lines[0].text)
    }

    @Test
    fun nestedSpanSiblingsAllContributeWords() {
        // 旧实现在共享 list 上判断「是否已产出」，会让后续兄弟节点被跳过。
        val xml = wrap(
            """
            <p begin="00:01.000" end="00:05.000">
              <span begin="00:01.000" end="00:02.000">一</span>
              <span ttm:role="x-bg"><span begin="00:02.000" end="00:03.000">和声</span></span>
              <span begin="00:04.000" end="00:05.000">二</span>
            </p>
            """
        )

        val doc = TtmlLyricParser.parse(xml)

        val main = doc.lines.first { !it.isBackground }
        assertEquals("一二", main.text)
        val bg = doc.lines.first { it.isBackground }
        assertEquals("和声", bg.text)
    }
}
