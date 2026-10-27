package com.qihe.clipflow.data.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QRC 逐字歌词解析。
 *
 * 与网易云 YRC 的关键差异是「文本在前、时间戳在后」：
 * `(start,dur)` 修饰它前面的那段文本，时间都是绝对毫秒。
 * 写反了就会整行错位，所以这里逐项钉住。
 */
class QrcLyricParserTest {

    @Test
    fun parsesWordLevelLine() {
        val doc = QrcLyricParser.parse("[0,2250]晴(0,160)天(160,160)")

        assertEquals(1, doc.lines.size)
        val line = doc.lines.first()
        assertEquals(0L, line.startMs)
        assertEquals(2, line.words.size)
        assertEquals("晴", line.words[0].text)
        assertEquals(0L, line.words[0].startMs)
        assertEquals(160L, line.words[0].endMs)
        assertEquals("天", line.words[1].text)
        assertEquals(160L, line.words[1].startMs)
        assertEquals(320L, line.words[1].endMs)
        assertEquals("晴天", line.text)
        assertEquals(LyricSource.QQ_QRC, doc.source)
    }

    @Test
    fun preservesSpacesBetweenWords() {
        val doc = QrcLyricParser.parse(
            "[190871,1984]For (190871,361)the (191232,172)first (191404,376)time(191780,1075)"
        )

        assertEquals(
            "For the first time",
            doc.lines.first().text,
        )
    }

    @Test
    fun parsesMultipleLinesSorted() {
        val doc = QrcLyricParser.parse(
            "[2000,1000]第(2000,500)二(2500,500)\n[1000,1000]第(1000,500)一(1500,500)"
        )

        assertEquals(2, doc.lines.size)
        assertEquals("第一", doc.lines[0].text)
        assertEquals("第二", doc.lines[1].text)
        assertEquals(1000L, doc.lines[0].startMs)
        assertEquals(2000L, doc.lines[1].startMs)
    }

    @Test
    fun extractsLyricContentFromXml() {
        val xml = """
            <QrcInfos>
              <LyricInfo>
                <Lyric_1 LyricType="1" LyricContent="[0,1000]你(0,500)好(500,500)"/>
              </LyricInfo>
            </QrcInfos>
        """.trimIndent()

        val doc = QrcLyricParser.parse(xml)

        assertEquals(1, doc.lines.size)
        assertEquals("你好", doc.lines.first().text)
    }

    @Test
    fun unescapesXmlEntities() {
        val xml = """<Lyric_1 LyricContent="[0,1000]a&amp;b(0,1000)"/>"""

        val doc = QrcLyricParser.parse(xml)

        assertEquals("a&b", doc.lines.first().text)
    }

    @Test
    fun keepsTrailingTextWithoutTimestamp() {
        // 末尾没有时间戳的残余文本应挂在最后一个词上，而不是被丢掉。
        val doc = QrcLyricParser.parse("[0,2000]你(0,500)好世界")

        val line = doc.lines.first()
        assertEquals("你好世界", line.text)
    }

    @Test
    fun lineWithoutWordTimestampsStillParses() {
        val doc = QrcLyricParser.parse("[0,3000]整行没有逐字")

        val line = doc.lines.first()
        assertEquals("整行没有逐字", line.text)
        assertEquals(false, line.isWordLevel)
    }

    @Test
    fun emptyInputYieldsEmptyDocument() {
        assertTrue(QrcLyricParser.parse("").isEmpty)
        assertTrue(QrcLyricParser.parse(null).isEmpty)
        assertTrue(QrcLyricParser.parse("no timestamps here").isEmpty)
    }
}
