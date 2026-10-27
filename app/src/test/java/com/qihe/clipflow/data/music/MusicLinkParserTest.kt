package com.qihe.clipflow.data.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicLinkParserTest {

    @Test
    fun songLinkWithQueryIsParsed() {
        assertEquals(
            MusicLink.Song(186016),
            MusicLinkParser.parse("https://music.163.com/song?id=186016"),
        )
    }

    @Test
    fun songLinkWithHashRouteIsParsed() {
        assertEquals(
            MusicLink.Song(186016),
            MusicLinkParser.parse("https://music.163.com/#/song?id=186016"),
        )
    }

    @Test
    fun mobileSongLinkIsParsed() {
        assertEquals(
            MusicLink.Song(12345),
            MusicLinkParser.parse("https://y.music.163.com/m/song?id=12345&uct2=abc"),
        )
    }

    @Test
    fun legacyPathSongIsParsed() {
        assertEquals(
            MusicLink.Song(186016),
            MusicLinkParser.parse("https://music.163.com/song/186016"),
        )
    }

    @Test
    fun playlistAndAlbumAreDistinguished() {
        assertEquals(
            MusicLink.Playlist(3778678),
            MusicLinkParser.parse("https://music.163.com/playlist?id=3778678"),
        )
        assertEquals(
            MusicLink.Album(32311),
            MusicLinkParser.parse("https://music.163.com/album?id=32311"),
        )
    }

    @Test
    fun bareNumericIdIsOnlyParsedWhenExplicitlyRequested() {
        // 纯数字既可能是 id 也可能是搜索词（「1999」），parse() 不再擅自当成 id。
        assertNull(MusicLinkParser.parse("186016"))
        assertEquals(MusicLink.Song(186016), MusicLinkParser.parseBareId("  186016 "))
        assertNull(MusicLinkParser.parseBareId("12"))
    }

    @Test
    fun shareTextWithEmbeddedLinkIsParsed() {
        val shareText = "分享周杰伦的单曲《晴天》https://music.163.com/song?id=186016 (来自@网易云音乐)"
        assertEquals(MusicLink.Song(186016), MusicLinkParser.parse(shareText))
    }

    @Test
    fun shortLinkIsDetectedButNotParsedLocally() {
        val short = "https://163cn.tv/abcdEFG"
        assertNull(MusicLinkParser.parse(short))
        assertTrue(MusicLinkParser.isShortLink(short))
        assertTrue(MusicLinkParser.looksLikeMusicInput(short))
        assertEquals(short, MusicLinkParser.shortLinkUrl(short))
    }

    @Test
    fun plainKeywordIsNotAMusicLink() {
        assertNull(MusicLinkParser.parse("晴天 周杰伦"))
        assertFalse(MusicLinkParser.looksLikeMusicInput("晴天"))
    }

    @Test
    fun arbitraryNumbersShorterThanThreeDigitsAreRejected() {
        assertNull(MusicLinkParser.parse("12"))
    }
}
