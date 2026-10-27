package com.qihe.clipflow.data.music

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

// ==================== 应用内统一模型 ====================

/** 一首歌的完整元数据，供列表、播放器、下载封装共用。 */
data class MusicTrack(
    val id: Long,
    val name: String,
    val artists: String,
    val album: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0,
    /** 已解析的播放直链，未解析时为空。 */
    val audioUrl: String = "",
) {
    val subtitle: String get() = listOf(artists, album).filter { it.isNotBlank() }.joinToString(" · ")

    val shareUrl: String get() = "https://music.163.com/song?id=$id"

    /** 列表、队列、下载去重都用它：网易云 id 全局唯一。 */
    val stableKey: String get() = "netease:$id"
}

/** 歌单 / 专辑的通用集合模型。 */
enum class MusicCollectionType(val label: String) {
    PLAYLIST("歌单"),
    ALBUM("专辑"),
    USER_PLAYLIST("我的歌单"),
}

data class MusicCollection(
    val id: Long,
    val name: String,
    val coverUrl: String = "",
    val creator: String = "",
    val description: String = "",
    val trackCount: Int = 0,
    val tracks: List<MusicTrack> = emptyList(),
    val type: MusicCollectionType = MusicCollectionType.PLAYLIST,
    val shareUrl: String = "",
)

/** 音乐页的入口类型，用于识别粘贴的链接。 */
sealed interface MusicLink {
    data class Song(val id: Long) : MusicLink
    data class Playlist(val id: Long) : MusicLink
    data class Album(val id: Long) : MusicLink
}

/** 解析后的可用音轨信息（跟随重定向之后的最终地址与体积）。 */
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

/** 音质档位，对应 `level` 参数。 */
enum class MusicQuality(val apiValue: String, val label: String, val bitrate: Int) {
    STANDARD("standard", "标准", 128_000),
    EXHIGH("exhigh", "较高", 192_000),
    LOSSLESS("lossless", "无损", 320_000),
    HIRES("hires", "Hi-Res", 999_000);

    companion object {
        fun fromKey(key: String?): MusicQuality =
            entries.firstOrNull { it.name == key } ?: STANDARD
    }
}

// ==================== 网易云账号 ====================

data class NeteaseAccount(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String = "",
    /** 0 普通用户 / 10 音乐包 / 11 黑胶 VIP。 */
    val vipType: Int = 0,
) {
    val isVip: Boolean get() = vipType > 0
}

data class NeteaseSession(
    val cookie: String,
    val account: NeteaseAccount,
)

enum class NeteaseQrStatus { WAITING, SCANNED, SUCCESS, EXPIRED, ERROR }

data class NeteaseQrCode(
    val key: String,
    val url: String,
)

data class NeteaseQrPoll(
    val status: NeteaseQrStatus,
    val cookie: String? = null,
    val message: String? = null,
)

// ==================== 接口原始结构 ====================
// music.163.com 的 /api/ 端点字段不统一：歌单详情用 ar/al/dt，
// 搜索用 artists/album/duration，这里都声明出来交给 toTrack() 归一。

@Keep
data class NeteaseArtist(val id: Long = 0, val name: String? = null)

@Keep
data class NeteaseAlbumBrief(
    val id: Long = 0,
    val name: String? = null,
    @SerializedName("picUrl") val picUrl: String? = null,
    @SerializedName("blurPicUrl") val blurPicUrl: String? = null,
    val artist: NeteaseArtist? = null,
    val description: String? = null,
)

@Keep
data class NeteaseSong(
    val id: Long = 0,
    val name: String? = null,
    val ar: List<NeteaseArtist>? = null,
    val artists: List<NeteaseArtist>? = null,
    val al: NeteaseAlbumBrief? = null,
    val album: NeteaseAlbumBrief? = null,
    val dt: Long? = null,
    val duration: Long? = null,
    val fee: Int? = null,
)

@Keep
data class NeteaseCreator(val userId: Long = 0, val nickname: String? = null)

@Keep
data class NeteasePlaylist(
    val id: Long = 0,
    val name: String? = null,
    @SerializedName("coverImgUrl") val coverImgUrl: String? = null,
    val description: String? = null,
    val trackCount: Int = 0,
    val tracks: List<NeteaseSong>? = null,
    val creator: NeteaseCreator? = null,
)

@Keep
data class NeteaseLyricText(val lyric: String? = null)

@Keep
data class NeteaseLyric(
    val lrc: NeteaseLyricText? = null,
    val tlyric: NeteaseLyricText? = null,
    val romalrc: NeteaseLyricText? = null,
    val klyric: NeteaseLyricText? = null,
)

@Keep
data class NeteaseSongUrl(
    val id: Long = 0,
    val url: String? = null,
    val br: Long? = null,
    val size: Long? = null,
    val level: String? = null,
    val type: String? = null,
    val code: Int? = null,
)

/** 把接口里的歌曲对象归一成应用内模型。 */
internal fun NeteaseSong.toTrack(): MusicTrack {
    val artistList = ar ?: artists.orEmpty()
    val albumBrief = al ?: album
    return MusicTrack(
        id = id,
        name = name.orEmpty(),
        artists = artistList.joinToString("/") { it.name.orEmpty() }.trim('/'),
        album = albumBrief?.name.orEmpty(),
        coverUrl = (albumBrief?.picUrl ?: albumBrief?.blurPicUrl).orEmpty().httpsUrl(),
        durationMs = dt ?: duration ?: 0L,
    )
}

internal fun String.httpsUrl(): String = when {
    isBlank() -> ""
    startsWith("http://") -> "https://" + removePrefix("http://")
    else -> this
}
