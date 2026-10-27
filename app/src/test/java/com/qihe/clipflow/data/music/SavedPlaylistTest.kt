package com.qihe.clipflow.data.music

import com.google.gson.annotations.SerializedName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 音乐页歌单的本地持久化。
 *
 * 这些解析函数直接读 DataStore 里的字符串，一旦对损坏数据抛异常，
 * 音乐页会在启动时崩溃；而 R8 混淆又可能让字段名对不上，
 * 所以「损坏数据安全降级」和「字段名固定」都是硬要求。
 */
class SavedPlaylistTest {

    @Test
    fun savedPlaylistsRoundTrip() {
        val playlists = listOf(
            SavedPlaylist(id = 1, name = "我的歌单", coverUrl = "https://a/b.jpg", trackCount = 12),
            SavedPlaylist(id = 2, name = "某张专辑", creator = "某人", isAlbum = true),
        )

        val decoded = parseSavedPlaylists(encodeSavedPlaylists(playlists))

        assertEquals(playlists, decoded)
    }

    @Test
    fun albumFlagSurvivesRoundTrip() {
        val decoded = parseSavedPlaylists(
            encodeSavedPlaylists(listOf(SavedPlaylist(id = 9, name = "专辑", isAlbum = true)))
        )

        assertTrue(decoded.single().isAlbum)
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

    /**
     * Gson 用 Unsafe 构造对象，JSON 缺 name 时字段是 null；
     * 若直接放进非空属性，UI 层会抛 NPE。解析阶段就要过滤掉。
     */
    @Test
    fun entriesWithoutNameAreDropped() {
        val raw = """[{"id":3},{"id":4,"name":""},{"id":5,"name":"保留"}]"""

        val decoded = parseSavedPlaylists(raw)

        assertEquals(1, decoded.size)
        assertEquals("保留", decoded.single().name)
    }

    /**
     * 字段名必须写死：release 开 R8 后若字段被改名，旧 JSON 的 key 就对不上，
     * 用户的歌单会被静默清空。
     *
     * 只解析手写 JSON 是不够的——属性名与 JSON key 同名时，即使删掉
     * @SerializedName 也照样解析成功。这里直接断言注解存在，才能挡住
     * 「注解被误删」这条真实的事故路径。
     */
    @Test
    fun everyPersistedFieldDeclaresSerializedName() {
        val expected = mapOf(
            "id" to "id",
            "name" to "name",
            "coverUrl" to "coverUrl",
            "creator" to "creator",
            "trackCount" to "trackCount",
            "shareUrl" to "shareUrl",
            "isAlbum" to "isAlbum",
        )
        val fields = SavedPlaylist::class.java.declaredFields
            .filterNot { it.isSynthetic }
            .associateBy { it.name }

        expected.forEach { (fieldName, serializedName) ->
            val field = fields[fieldName]
            assertTrue("缺少字段 $fieldName", field != null)
            val annotation = field!!.getAnnotation(SerializedName::class.java)
            assertTrue("字段 $fieldName 缺少 @SerializedName", annotation != null)
            assertEquals(serializedName, annotation!!.value)
        }
    }

    /**
     * JSON 里显式写 `"name": null` 时，Gson 会把 null 反射进这个非空属性。
     * 若解析时用 isNotBlank() 就会抛 NPE，被外层 runCatching 吞掉后
     * 整份歌单都会退回空列表——正好是这条防线要防的静默清空。
     */
    @Test
    fun explicitNullNameDoesNotWipeWholeList() {
        val raw = """[{"id":1,"name":null},{"id":2,"name":"保留"}]"""

        val decoded = parseSavedPlaylists(raw)

        assertEquals(1, decoded.size)
        assertEquals("保留", decoded.single().name)
    }

    @Test
    fun parsesHandWrittenJsonWithStableKeys() {
        val raw = """
            [{"id":42,"name":"通勤","coverUrl":"https://x","creator":"我",
              "trackCount":8,"shareUrl":"https://music.163.com/playlist?id=42","isAlbum":false}]
        """.trimIndent()

        val decoded = parseSavedPlaylists(raw).single()

        assertEquals(42L, decoded.id)
        assertEquals("通勤", decoded.name)
        assertEquals("https://x", decoded.coverUrl)
        assertEquals("我", decoded.creator)
        assertEquals(8, decoded.trackCount)
        assertEquals("https://music.163.com/playlist?id=42", decoded.shareUrl)
        assertFalse(decoded.isAlbum)
    }

    @Test
    fun aliasesRoundTrip() {
        val aliases = mapOf("1" to "通勤", "2" to "睡前")

        assertEquals(aliases, parsePlaylistAliases(encodePlaylistAliases(aliases)))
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

        assertEquals(order, parsePlaylistOrder(encodePlaylistOrder(order)))
    }

    @Test
    fun invalidOrderEntriesAreDropped() {
        assertEquals(listOf(4L), parsePlaylistOrder("[0,-2,4]"))
    }

    @Test
    fun brokenOrderFallsBackToEmpty() {
        assertTrue(parsePlaylistOrder(null).isEmpty())
        assertTrue(parsePlaylistOrder("nope").isEmpty())
    }
}
