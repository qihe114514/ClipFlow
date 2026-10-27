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
 * - 分享文本「分享周杰伦的单曲《晴天》https://163cn.tv/xxxx」→ 纯数字 id 兜底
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

        // QQ 音乐链接先判定（域名不同，不会和网易云混淆）。
        QqMusicLinkParser.parse(value)?.let { return it }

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
        return parse(value) != null ||
            value.contains("163cn.tv", ignoreCase = true) ||
            QqMusicLinkParser.looksLikeQqMusic(value)
    }

    /** 短链 163cn.tv 无法在本地解析出 id，需要先跟随重定向。 */
    fun isShortLink(rawInput: String?): Boolean =
        rawInput?.contains("163cn.tv", ignoreCase = true) == true

    fun shortLinkUrl(rawInput: String): String? =
        Regex("""https?://163cn\.tv/\S+""", RegexOption.IGNORE_CASE).find(rawInput)?.value
}
