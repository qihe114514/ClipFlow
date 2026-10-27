package com.qihe.clipflow.data.music

/**
 * 网易云链接识别（纯函数，便于单测）。
 *
 * 支持的形态：
 * - https://music.163.com/song?id=186016
 * - https://music.163.com/#/song?id=186016
 * - https://y.music.163.com/m/song?id=186016
 * - https://music.163.com/playlist?id=3778678
 * - https://music.163.com/album?id=32311
 * - 分享文本「分享周杰伦的单曲《晴天》https://163cn.tv/xxxx」→ 短链需跟随跳转
 */
object MusicLinkParser {

    private val songPattern = Regex("""(?i)music\.163\.com/(?:#/)?(?:m/)?song[^"\s]*?[?&]id=(\d+)""")
    private val playlistPattern = Regex("""(?i)music\.163\.com/(?:#/)?(?:my/)?(?:m/)?(?:playlist|music/playlist)[^"\s]*?[?&]id=(\d+)""")
    private val albumPattern = Regex("""(?i)music\.163\.com/(?:#/)?(?:m/)?album[^"\s]*?[?&]id=(\d+)""")
    private val legacySongPattern = Regex("""(?i)music\.163\.com/(?:#/)?(?:m/)?(?:dj/)?song/(\d+)""")
    private val legacyPlaylistPattern = Regex("""(?i)music\.163\.com/(?:#/)?(?:m/)?playlist/(\d+)""")
    private val bareIdPattern = Regex("""^\s*(\d{3,})\s*$""")

    fun parse(rawInput: String?): MusicLink? {
        val value = rawInput?.trim().orEmpty()
        if (value.isEmpty()) return null

        albumPattern.find(value)?.let { return MusicLink.Album(it.groupValues[1].toLong()) }
        playlistPattern.find(value)?.let { return MusicLink.Playlist(it.groupValues[1].toLong()) }
        legacyPlaylistPattern.find(value)?.let { return MusicLink.Playlist(it.groupValues[1].toLong()) }
        songPattern.find(value)?.let { return MusicLink.Song(it.groupValues[1].toLong()) }
        legacySongPattern.find(value)?.let { return MusicLink.Song(it.groupValues[1].toLong()) }
        return null
    }

    /**
     * 纯数字输入：既可能是歌曲 id，也可能是搜索词（「1999」「2002」）。
     * 只有在用户明确选择「按 id 打开」时才调用它，避免把搜索词误当 id。
     */
    fun parseBareId(rawInput: String?): MusicLink.Song? {
        val value = rawInput?.trim().orEmpty()
        return bareIdPattern.find(value)?.let { MusicLink.Song(it.groupValues[1].toLong()) }
    }

    /** 该文本是否像是一个音乐链接（用于输入框提示）。 */
    fun looksLikeMusicInput(rawInput: String?): Boolean {
        val value = rawInput?.trim().orEmpty()
        if (value.isEmpty()) return false
        return parse(value) != null || value.contains("163cn.tv", ignoreCase = true)
    }

    /** 短链 163cn.tv 无法在本地解析出 id，需要先跟随重定向。 */
    fun isShortLink(rawInput: String?): Boolean =
        rawInput?.contains("163cn.tv", ignoreCase = true) == true

    fun shortLinkUrl(rawInput: String): String? =
        Regex("""https?://163cn\.tv/\S+""", RegexOption.IGNORE_CASE).find(rawInput)?.value

    /** 跟随短链重定向，拿到真实地址后交给 [parse]。 */
    fun resolveShortLink(shortUrl: String): String? = runCatching {
        val request = okhttp3.Request.Builder()
            .url(shortUrl)
            .get()
            .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            .build()
        com.qihe.clipflow.util.AppHttp.shared.newCall(request).execute().use { response ->
            response.request.url.toString()
        }
    }.getOrNull()
}
