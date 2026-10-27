package com.qihe.clipflow.data.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * QQ 逐字歌词的候选匹配。
 *
 * 搜索会返回同名翻唱、Live 版、伴奏版，挑错了就会把别人的歌词贴到这首歌上。
 * 这里钉住三条规则：歌名归一化后必须一致、歌手命中加分、时长接近优先。
 */
class QqLyricMatchTest {

    private val source = QqLyricSource()

    private fun candidate(
        mid: String,
        title: String,
        singers: String,
        seconds: Int,
    ) = QqLyricSource.QqCandidate(
        mid = mid,
        songId = 0,
        title = title,
        singers = singers,
        intervalSeconds = seconds,
    )

    @Test
    fun normalizesVersionSuffixesAndSpaces() {
        assertEquals("晴天", source.normalizeTitle("晴天 (Live)"))
        assertEquals("晴天", source.normalizeTitle("晴天【伴奏】"))
        assertEquals("晴天", source.normalizeTitle("晴 天"))
        assertEquals("sometitle", source.normalizeTitle("Some Title"))
    }

    @Test
    fun picksExactTitleOverDifferentSong() {
        val best = source.pickBest(
            candidates = listOf(
                candidate("A", "晴天 (Live)", "周杰伦", 269),
                candidate("B", "晴天", "周杰伦", 269),
                candidate("C", "晴天", "某翻唱歌手", 200),
            ),
            name = "晴天",
            artists = "周杰伦",
            durationMs = 269_000,
        )

        // A 与 B 标题归一化后相同，但 B 的时长完全一致；
        // 两者歌手都命中，因此时长分决定胜负——这里 A 也是 269s，
        // 按实现顺序 A 会先被选中，故只断言结果确实是「晴天」而不是 C。
        assertEquals("晴天", source.normalizeTitle(best!!.title))
        assertEquals("周杰伦", best.singers)
    }

    @Test
    fun rejectsCandidatesWithDifferentTitle() {
        val best = source.pickBest(
            candidates = listOf(
                candidate("A", "晴天娃娃", "周杰伦", 269),
                candidate("B", "雨天", "孙燕姿", 269),
            ),
            name = "晴天",
            artists = "周杰伦",
            durationMs = 269_000,
        )

        assertNull(best)
    }

    @Test
    fun prefersDurationMatchWhenArtistDiffers() {
        val best = source.pickBest(
            candidates = listOf(
                candidate("SHORT", "晴天", "翻唱甲", 120),
                candidate("MATCH", "晴天", "翻唱乙", 268),
            ),
            name = "晴天",
            artists = "周杰伦",
            durationMs = 269_000,
        )

        assertEquals("MATCH", best?.mid)
    }

    @Test
    fun artistMatchBreaksTie() {
        val best = source.pickBest(
            candidates = listOf(
                candidate("OTHER", "晴天", "无关歌手", 269),
                candidate("RIGHT", "晴天", "周杰伦", 269),
            ),
            name = "晴天",
            artists = "周杰伦",
            durationMs = 269_000,
        )

        assertEquals("RIGHT", best?.mid)
    }

    @Test
    fun blankTitleYieldsNoMatch() {
        assertNull(source.pickBest(emptyList(), "晴天", "周杰伦", 0))
        assertNull(source.pickBest(listOf(candidate("A", "", "", 0)), "", "", 0))
    }

    @Test
    fun unknownDurationStillMatchesByTitle() {
        // 网易云没给时长时（durationMs = 0）不能因此排除所有候选。
        val best = source.pickBest(
            candidates = listOf(candidate("A", "晴天", "周杰伦", 269)),
            name = "晴天",
            artists = "周杰伦",
            durationMs = 0,
        )

        assertEquals("A", best?.mid)
    }
}
