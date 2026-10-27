package com.qihe.clipflow.data.music

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

/**
 * QQ 音乐接口模型（`/api/qqmusic`）。
 *
 * 接口文档给出的参数是 `url`（歌曲/歌单/专辑详情页链接）、`type`（song/mv/search）、
 * `name`（搜索词）、`n`/`page`/`count`（分页）。返回字段没有稳定文档，
 * 因此这里统一用宽松的 Gson 解析 + 手动取值，字段缺失时给出明确错误而不是崩溃。
 */
@Keep
data class QqSongBrief(
    val songmid: String? = null,
    @SerializedName("songMid") val songMidAlt: String? = null,
    val mid: String? = null,
    val name: String? = null,
    val title: String? = null,
    val singer: List<QqSinger>? = null,
    val album: QqAlbumBrief? = null,
    @SerializedName("albumname") val albumName: String? = null,
    @SerializedName("albumName") val albumNameAlt: String? = null,
    val interval: Int? = null,
) {
    val id: String get() = songmid ?: songMidAlt ?: mid ?: ""
    val displayName: String get() = name ?: title.orEmpty()
    val displayArtists: String get() = singer.orEmpty().joinToString("/") { it.name.orEmpty() }
    val displayAlbum: String get() = album?.name ?: albumName ?: albumNameAlt.orEmpty()
    val coverUrl: String
        get() = album?.mid?.takeIf { it.isNotBlank() }?.let {
            "https://y.gtimg.cn/music/photo_new/T002R300x300M000$it.jpg"
        }.orEmpty()
}

@Keep
data class QqSinger(val name: String? = null, val mid: String? = null)

@Keep
data class QqAlbumBrief(val name: String? = null, val mid: String? = null)

/** QQ 音乐链接类型。 */
object QqMusicLinkParser {

    private val songPattern = Regex("""(?i)y\.qq\.com/(?:n/ryqq/)?songDetail/([0-9A-Za-z]+)""")
    private val playlistPattern = Regex("""(?i)y\.qq\.com/n/ryqq/playlist/(\d+)""")
    private val albumPattern = Regex("""(?i)y\.qq\.com/n/ryqq/albumDetail/([0-9A-Za-z]+)""")
    private val shortPattern = Regex("""(?i)c6\.y\.qq\.com/\S+""")

    fun parse(rawInput: String?): MusicLink? {
        val value = rawInput?.trim().orEmpty()
        if (value.isEmpty()) return null
        playlistPattern.find(value)?.let { return MusicLink.QqPlaylist(it.groupValues[1]) }
        albumPattern.find(value)?.let { return MusicLink.QqAlbum(it.groupValues[1]) }
        songPattern.find(value)?.let { return MusicLink.QqSong(it.groupValues[1]) }
        return null
    }

    fun looksLikeQqMusic(rawInput: String?): Boolean {
        val value = rawInput.orEmpty()
        return value.contains("y.qq.com", ignoreCase = true)
    }

    fun isShortLink(rawInput: String?): Boolean =
        shortPattern.containsMatchIn(rawInput.orEmpty())

    fun shortLinkUrl(rawInput: String): String? = shortPattern.find(rawInput)?.value
}
