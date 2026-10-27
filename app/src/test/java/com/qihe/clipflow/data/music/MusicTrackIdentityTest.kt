package com.qihe.clipflow.data.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 两个平台的曲目共用 `Set<Long>` 做选中/已下载状态，id 空间必须互不重叠。
 * 网易云真实 id 恒为正数，QQ 曲目在本地映射为负数。
 */
class MusicTrackIdentityTest {

    private fun qqBrief(mid: String) = QqSongBrief(
        songmid = mid,
        name = "测试歌曲",
        singer = listOf(QqSinger(name = "歌手")),
        album = QqAlbumBrief(name = "专辑", mid = "002fRO0N4FftzY"),
        interval = 245,
    )

    @Test
    fun qqTrackUsesNegativeIdSoItCannotCollideWithNetease() {
        val track = qqBrief("001AR7cQ0kFNyr").toTrack()

        assertTrue(track.id < 0)
        assertEquals(MusicPlatform.QQ, track.platform)
        assertEquals("001AR7cQ0kFNyr", track.qqMid)
    }

    @Test
    fun differentQqMidsProduceDifferentIds() {
        val a = qqBrief("001AR7cQ0kFNyr").toTrack()
        val b = qqBrief("0039MnYb0qxYhV").toTrack()

        assertNotEquals(a.id, b.id)
    }

    @Test
    fun qqTrackCarriesDisplayMetadata() {
        val track = qqBrief("001AR7cQ0kFNyr").toTrack()

        assertEquals("测试歌曲", track.name)
        assertEquals("歌手", track.artists)
        assertEquals("专辑", track.album)
        assertEquals(245_000L, track.durationMs)
        assertTrue(track.coverUrl.contains("002fRO0N4FftzY"))
        assertTrue(track.shareUrl.contains("001AR7cQ0kFNyr"))
    }

    @Test
    fun neteaseTracksKeepTheirRealPositiveId() {
        val track = MusicTrack(id = 186016, name = "晴天", artists = "周杰伦")

        assertTrue(track.id > 0)
        assertEquals("https://music.163.com/song?id=186016", track.shareUrl)
        assertEquals("netease:186016", track.stableKey)
    }

    @Test
    fun stableKeysDifferAcrossPlatforms() {
        val netease = MusicTrack(id = 186016, name = "晴天", artists = "周杰伦")
        val qq = qqBrief("186016").toTrack()

        assertNotEquals(netease.stableKey, qq.stableKey)
        assertNotEquals(netease.id, qq.id)
    }
}
