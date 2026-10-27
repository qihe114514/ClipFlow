package com.qihe.clipflow.data.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音乐页手动歌单的本地持久化格式。
 *
 * 这些解析函数直接读 DataStore 里的字符串，一旦对损坏数据抛异常，
 * 音乐页会在启动时崩溃，所以每条都要能安全降级。
 */
class SavedPlaylistTest {

    @Test
    fun savedPlaylistsRoundTrip() {
        val playlists = listOf(
            SavedPlaylist(id = 1, name = "我的歌单", coverUrl = "https://a/b.jpg", trackCount = 12),
            SavedPlaylist(id = 2, name = "另一个", creator = "某人"),
        )

        val encoded = encodeSavedPlaylists(playlists)
        val decoded = parseSavedPlaylists(encoded)

        assertEquals(playlists, decoded)
    }

    @Test
    fun emptyOrBrokenInputYieldsEmptyList() {
        assertTrue(parseSavedPlaylists(null).isEmpty())
        assertTrue(parseSavedPlaylists("").isEmpty())
        assertTrue(parseSavedPlaylists("not json").isEmpty())
        assertTrue(parseSavedPlaylists("{\"a\":1}").isEmpty())
    }

    @Test
    fun entriesWithInvalidIdAreDropped() {
        val raw = """[{"id":0,"name":"坏数据"},{"id":5,"name":"好的"}]"""

        val decoded = parseSavedPlaylists(raw)

        assertEquals(1, decoded.size)
        assertEquals(5L, decoded.first().id)
    }

    @Test
    fun aliasesRoundTrip() {
        val aliases = mapOf("1" to "通勤", "2" to "睡前")

        val decoded = parsePlaylistAliases(encodePlaylistAliases(aliases))

        assertEquals(aliases, decoded)
    }

    @Test
    fun blankAliasesAreDropped() {
        val decoded = parsePlaylistAliases(encodePlaylistAliases(mapOf("1" to "  ", "2" to "有效")))

        assertEquals(mapOf("2" to "有效"), decoded)
    }

    @Test
    fun brokenAliasesFallBackToEmpty() {
        assertTrue(parsePlaylistAliases(null).isEmpty())
        assertTrue(parsePlaylistAliases("[]").isEmpty())
        assertTrue(parsePlaylistAliases("garbage").isEmpty())
    }

    @Test
    fun orderRoundTripPreservesSequence() {
        val order = listOf(7L, 3L, 11L)

        val decoded = parsePlaylistOrder(encodePlaylistOrder(order))

        assertEquals(order, decoded)
    }

    @Test
    fun invalidOrderEntriesAreDropped() {
        val decoded = parsePlaylistOrder("[0,-2,4]")

        assertEquals(listOf(4L), decoded)
    }

    @Test
    fun brokenOrderFallsBackToEmpty() {
        assertTrue(parsePlaylistOrder(null).isEmpty())
        assertTrue(parsePlaylistOrder("nope").isEmpty())
    }
}
