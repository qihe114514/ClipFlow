package com.qihe.clipflow.data.music.lyric

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 歌词来自网络，必须拒绝 DOCTYPE / 外部实体（XXE）。
 *
 * 即使解析器不支持某个加固 feature，也不应该把 `file://` 内容读进来。
 */
class TtmlXxeTest {

    @Test
    fun doctypeWithExternalEntityIsRejected() {
        val malicious = """
            <?xml version="1.0"?>
            <!DOCTYPE tt [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <tt xmlns="http://www.w3.org/ns/ttml"><body><div>
              <p begin="00:01.000" end="00:02.000">&xxe;</p>
            </div></body></tt>
        """.trimIndent()

        val doc = TtmlLyricParser.parse(malicious)

        // 要么直接解析失败（空文档），要么实体没有被展开。
        doc.lines.forEach { line ->
            assertTrue("不应读到本地文件内容", !line.text.contains("root:"))
        }
    }

    @Test
    fun billionLaughsStyleEntityExpansionDoesNotHang() {
        val malicious = """
            <?xml version="1.0"?>
            <!DOCTYPE lolz [
              <!ENTITY lol "lol">
              <!ENTITY lol2 "&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;&lol;">
            ]>
            <tt xmlns="http://www.w3.org/ns/ttml"><body><div>
              <p begin="00:01.000" end="00:02.000">&lol2;</p>
            </div></body></tt>
        """.trimIndent()

        val start = System.currentTimeMillis()
        val doc = TtmlLyricParser.parse(malicious)
        val elapsed = System.currentTimeMillis() - start

        assertTrue("实体展开不应耗时过久（实际 ${elapsed}ms）", elapsed < 3_000)
        assertTrue("实体不应被展开成大量文本", doc.lines.all { it.text.length < 200 })
    }

    @Test
    fun normalDocumentStillParsesAfterHardening() {
        val ok = """
            <tt xmlns="http://www.w3.org/ns/ttml"><body><div>
              <p begin="00:01.000" end="00:02.000">正常歌词</p>
            </div></body></tt>
        """.trimIndent()

        val doc = TtmlLyricParser.parse(ok)

        assertTrue(doc.lines.any { it.text.contains("正常歌词") })
    }
}
