package com.qihe.clipflow.data.music

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

// ==================== 网易云音乐接口模型 ====================
// 对应 https://api.bugpk.com/api/163_music
// 通用返回：{ "code": 200, "msg": "...", "data": ... }

@Keep
data class NeteaseEnvelope<T>(
    val code: Int? = null,
    val msg: String? = null,
    val data: T? = null
)

/** 搜索结果（type=search）。 */
@Keep
data class NeteaseSearchData(
    val songs: List<NeteaseSongBrief>? = null,
    val total: Int? = null
)

@Keep
data class NeteaseSongBrief(
    val id: Long = 0,
    val name: String? = null,
    val artists: String? = null,
    val album: String? = null,
    @SerializedName("picUrl") val picUrl: String? = null,
    val duration: Long? = null
)

/** 歌曲详情（type=song）。 */
@Keep
data class NeteaseSongDetail(
    val id: Long = 0,
    val name: String? = null,
    val album: String? = null,
    val singer: String? = null,
    @SerializedName("picimg") val picImg: String? = null
)

/** 播放直链（type=url）。 */
@Keep
data class NeteaseSongUrl(
    val id: String? = null,
    val url: String? = null,
    val br: Long? = null,
    val level: String? = null,
    val size: Long? = null,
    val md5: String? = null
)

/** 歌词（type=lyric）：lrc 为行级，klyric 为逐字（可能为空）。 */
@Keep
data class NeteaseLyric(
    val lrc: String? = null,
    val tlyric: String? = null,
    val romalrc: String? = null,
    val klyric: String? = null
)

/** 歌单（type=playlist）。 */
@Keep
data class NeteasePlaylist(
    val id: Long = 0,
    val name: String? = null,
    @SerializedName("coverImgUrl") val coverImgUrl: String? = null,
    val creator: String? = null,
    val trackCount: Int = 0,
    val description: String? = null,
    val tracks: List<NeteaseSongBrief>? = null
)

/** 专辑（type=album）。 */
@Keep
data class NeteaseAlbum(
    val id: Long = 0,
    val name: String? = null,
    @SerializedName("coverImgUrl") val coverImgUrl: String? = null,
    val artist: String? = null,
    val publishTime: Long? = null,
    val description: String? = null,
    val songs: List<NeteaseSongBrief>? = null
)

/** 解析后的可用音轨信息（跟随 302 之后的最终地址与体积）。 */
data class ResolvedStream(
    val url: String,
    val contentLength: Long = 0,
    val mimeType: String = "audio/mpeg",
) {
    /** 从实际字节数与接口给出的时长估算码率，用于如实标注音质。 */
    fun estimatedBitrateKbps(durationMs: Long): Int? {
        if (contentLength <= 0 || durationMs <= 0) return null
        return ((contentLength * 8) / durationMs).toInt().takeIf { it in 32..1411 }
    }
}

// ==================== 应用内统一模型 ====================

/** 音乐平台。接口目前只覆盖网易云，保留枚举便于后续接 QQ 音乐。 */
enum class MusicPlatform(val label: String, val apiValue: String) {
    NETEASE("网易云音乐", "netease"),
    QQ("QQ 音乐", "tencent")
}

/** 音质档位，按接口文档的 level 取值。 */
enum class MusicQuality(val apiValue: String, val label: String) {
    STANDARD("standard", "标准 128K"),
    EXHIGH("exhigh", "极高 320K"),
    LOSSLESS("lossless", "无损"),
    HIRES("hires", "Hi-Res"),
    JYMASTER("jymaster", "超清母带");

    companion object {
        fun fromKey(key: String?): MusicQuality =
            entries.firstOrNull { it.name == key } ?: STANDARD
    }
}

/** 一首歌的完整元数据，供列表、播放器、下载封装共用。 */
data class MusicTrack(
    val id: Long,
    val name: String,
    val artists: String,
    val album: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0,
    val platform: MusicPlatform = MusicPlatform.NETEASE,
    /** 已解析的播放直链，未解析时为空。 */
    val audioUrl: String = "",
    /** 音质标签，用于展示与实际下载档位说明。 */
    val quality: MusicQuality = MusicQuality.STANDARD,
    /** QQ 音乐的歌曲 mid；网易云为空。接口按 mid 而不是数字 id 查询。 */
    val qqMid: String = "",
) {
    val subtitle: String get() = listOf(artists, album).filter { it.isNotBlank() }.joinToString(" · ")

    val shareUrl: String
        get() = when (platform) {
            MusicPlatform.NETEASE -> "https://music.163.com/song?id=$id"
            MusicPlatform.QQ -> "https://y.qq.com/n/ryqq/songDetail/$qqMid"
        }

    /**
     * 列表/队列里的稳定唯一键。
     * 网易云为正 id，QQ 曲目在本地映射为负 id（见 QqSongBrief.toTrack），
     * 两者不重叠，因此 `id` 本身已可安全用于选中集合与 LazyColumn key。
     */
    val stableKey: String get() = "${platform.apiValue}:${if (qqMid.isNotBlank()) qqMid else id.toString()}"
}

/** 歌单/专辑的通用集合模型。 */
data class MusicCollection(
    val id: Long,
    val name: String,
    val coverUrl: String = "",
    val creator: String = "",
    val description: String = "",
    val trackCount: Int = 0,
    val tracks: List<MusicTrack> = emptyList(),
    val platform: MusicPlatform = MusicPlatform.NETEASE,
)

/** 音乐页的入口类型，用于识别粘贴的链接。 */
sealed interface MusicLink {
    data class Song(val id: Long) : MusicLink
    data class Playlist(val id: Long) : MusicLink
    data class Album(val id: Long) : MusicLink

    // QQ 音乐：歌曲用字符 mid，歌单/专辑 id 也可能不是纯数字，所以独立成三种。
    data class QqSong(val mid: String) : MusicLink
    data class QqPlaylist(val id: String) : MusicLink
    data class QqAlbum(val id: String) : MusicLink
}
