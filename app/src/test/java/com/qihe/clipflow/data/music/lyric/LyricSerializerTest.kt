package com.qihe.clipflow.data.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricSerializerTest {

    private val wordDoc = LyricDocument(
        lines = listOf(
            LyricLine(
                startMs = 1_000L,
                endMs = 3_000L,
                words = listOf(
                    LyricWord(1_000L, 1_500L, "我"),
                    LyricWord(1_500L, 2_000L, "不"),
                    LyricWord(2_000L, 3_000L, "难过"),
                ),
                translated = "I am not sad",
            ),
            LyricLine(3_000L, 5_000L, listOf(LyricWord(3_000L, 5_000L, "第二句"))),
        ),
        source = LyricSource.TTML,
    )

    @Test
    fun lrcOutputUsesEnhancedA2Tags() {
        val lrc = LyricSerializer.toLrc(wordDoc, includeTranslation = false)

        assertTrue(lrc.startsWith("[00:01.00]<00:01.00>我<00:01.50>不<00:02.00>难过"))
        assertTrue(lrc.contains("[00:03.00]第二句"))
    }

    @Test
    fun translationIsWrittenAsADuplicateTimedLine() {
        val lrc = LyricSerializer.toLrc(wordDoc, includeTranslation = true)

        assertTrue(lrc.contains("[00:01.00]I am not sad"))
    }

    @Test
    fun inlineOutputPutsATimestampBeforeEachWord() {
        val lrc = LyricSerializer.toInlineLrc(wordDoc)

        assertTrue(lrc.contains("[00:01.00]我[00:01.50]不[00:02.00]难过"))
    }

    @Test
    fun lineLevelDocumentStaysPlain() {
        val plain = LyricDocument(
            lines = listOf(LyricLine(1_000L, 2_000L, listOf(LyricWord(1_000L, 2_000L, "一句")))),
            source = LyricSource.PLAIN_LRC,
        )
        val lrc = LyricSerializer.toLrc(plain)

        assertEquals("[00:01.00]一句", lrc)
    }

    @Test
    fun timeFormattingHandlesHoursByMinutes() {
        assertEquals("[00:00.00]", LyricSerializer.formatTime(0))
        assertEquals("[01:05.50]", LyricSerializer.formatTime(65_500))
        assertEquals("[60:00.00]", LyricSerializer.formatTime(3_600_000))
    }

    @Test
    fun emptyDocumentSerializesToEmptyString() {
        assertEquals("", LyricSerializer.toLrc(LyricDocument.EMPTY))
        assertEquals("", LyricSerializer.toInlineLrc(LyricDocument.EMPTY))
    }

    @Test
    fun backgroundLinesAreOmittedFromOutput() {
        val withBackground = LyricDocument(
            lines = listOf(
                LyricLine(0L, 1_000L, listOf(LyricWord(0L, 1_000L, "主"))),
                LyricLine(0L, 1_000L, listOf(LyricWord(0L, 1_000L, "和声")), isBackground = true),
            ),
            source = LyricSource.TTML,
        )
        val lrc = LyricSerializer.toLrc(withBackground)

        assertTrue(lrc.contains("主"))
        assertTrue(!lrc.contains("和声"))
    }
}
