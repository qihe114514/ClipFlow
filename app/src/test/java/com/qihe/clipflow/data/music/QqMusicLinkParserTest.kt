package com.qihe.clipflow.data.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QqMusicLinkParserTest {

    @Test
    fun songDetailLinkProducesQqSong() {
        assertEquals(
            MusicLink.QqSong("001AR7cQ0kFNyr"),
            QqMusicLinkParser.parse("https://y.qq.com/n/ryqq/songDetail/001AR7cQ0kFNyr"),
        )
    }

    @Test
    fun legacySongDetailPathAlsoWorks() {
        assertEquals(
            MusicLink.QqSong("0039MnYb0qxYhV"),
            QqMusicLinkParser.parse("https://y.qq.com/songDetail/0039MnYb0qxYhV"),
        )
    }

    @Test
    fun playlistAndAlbumAreDistinguishedByPath() {
        assertEquals(
            MusicLink.QqPlaylist("7011264340"),
            QqMusicLinkParser.parse("https://y.qq.com/n/ryqq/playlist/7011264340"),
        )
        assertEquals(
            MusicLink.QqAlbum("002fRO0N4FftzY"),
            QqMusicLinkParser.parse("https://y.qq.com/n/ryqq/albumDetail/002fRO0N4FftzY"),
        )
    }

    @Test
    fun qqLinksAreRoutedThroughTheUnifiedParser() {
        // 网易云解析器不能把 QQ 链接误判成歌曲 id。
        assertEquals(
            MusicLink.QqSong("001AR7cQ0kFNyr"),
            MusicLinkParser.parse("https://y.qq.com/n/ryqq/songDetail/001AR7cQ0kFNyr"),
        )
    }

    @Test
    fun neteaseLinksStillParseAsNetease() {
        assertEquals(
            MusicLink.Song(186016),
            MusicLinkParser.parse("https://music.163.com/song?id=186016"),
        )
    }

    @Test
    fun unrelatedSectionOfQqSiteIsNotASong() {
        assertNull(QqMusicLinkParser.parse("https://y.qq.com/n/ryqq/toplist/26"))
        assertTrue(QqMusicLinkParser.looksLikeQqMusic("https://y.qq.com/n/ryqq/toplist/26"))
    }

    @Test
    fun nonQqTextIsRejected() {
        assertNull(QqMusicLinkParser.parse("https://music.163.com/song?id=1"))
        assertNull(QqMusicLinkParser.parse("晴天"))
        assertTrue(!QqMusicLinkParser.looksLikeQqMusic("晴天"))
    }

    @Test
    fun sharesThroughUnifiedLooksLikeMusicInput() {
        assertTrue(MusicLinkParser.looksLikeMusicInput("https://y.qq.com/n/ryqq/songDetail/001AR7cQ0kFNyr"))
    }
}
