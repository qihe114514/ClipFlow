package com.qihe.clipflow.ui.music.lyric

import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.lyric.LyricLine
import com.qihe.clipflow.data.music.lyric.LyricSource
import com.qihe.clipflow.data.music.lyric.LyricWord
import org.junit.Assert.assertEquals
import org.junit.Test

class LineProgressTest {

    private fun wordLine(words: List<LyricWord>) = LyricLine(
        startMs = words.first().startMs,
        endMs = words.last().endMs,
        words = words,
    )

    @Test
    fun lineLevelProgressIsLinearOverTime() {
        val line = LyricLine(
            startMs = 1_000L,
            endMs = 3_000L,
            words = listOf(LyricWord(1_000L, 3_000L, "整行")),
        )

        assertEquals(0f, lineProgress(line, 1_000L), 0.001f)
        assertEquals(0.5f, lineProgress(line, 2_000L), 0.001f)
        assertEquals(1f, lineProgress(line, 3_000L), 0.001f)
    }

    @Test
    fun progressClampsBeforeAndAfterTheLine() {
        val line = LyricLine(
            startMs = 5_000L,
            endMs = 7_000L,
            words = listOf(LyricWord(5_000L, 7_000L, "abcd")),
        )

        assertEquals(0f, lineProgress(line, 0L), 0.001f)
        assertEquals(1f, lineProgress(line, 99_000L), 0.001f)
    }

    @Test
    fun wordLevelProgressAdvancesPerWord() {
        // 两个字，各 1 秒：第一秒结束时应完成 50%。
        val line = wordLine(
            listOf(
                LyricWord(0L, 1_000L, "一"),
                LyricWord(1_000L, 2_000L, "二"),
            )
        )

        assertEquals(0f, lineProgress(line, 0L), 0.001f)
        assertEquals(0.5f, lineProgress(line, 1_000L), 0.001f)
        assertEquals(1f, lineProgress(line, 2_000L), 0.001f)
    }

    @Test
    fun partialWordContributesProportionally() {
        val line = wordLine(listOf(LyricWord(0L, 1_000L, "一二")))

        assertEquals(0.5f, lineProgress(line, 500L), 0.001f)
    }

    @Test
    fun multiCharacterWordsAreWeightedByCharacterCount() {
        // "一二三" 占 3 字 0~1s，"四" 占 1 字 1~2s。
        val line = wordLine(
            listOf(
                LyricWord(0L, 1_000L, "一二三"),
                LyricWord(1_000L, 2_000L, "四"),
            )
        )

        assertEquals(0.75f, lineProgress(line, 1_000L), 0.001f)
        assertEquals(1f, lineProgress(line, 2_000L), 0.001f)
    }

    @Test
    fun singleWordDocumentIsNotWordLevel() {
        val doc = LyricDocument(
            lines = listOf(
                LyricLine(0L, 1_000L, listOf(LyricWord(0L, 1_000L, "只有一句"))),
            ),
            source = LyricSource.PLAIN_LRC,
        )

        assertEquals(false, doc.isWordLevel)
    }

    @Test
    fun multiWordDocumentIsWordLevel() {
        val doc = LyricDocument(
            lines = listOf(
                wordLine(listOf(LyricWord(0L, 500L, "多"), LyricWord(500L, 1_000L, "字"))),
            ),
            source = LyricSource.TTML,
        )

        assertEquals(true, doc.isWordLevel)
    }
}
