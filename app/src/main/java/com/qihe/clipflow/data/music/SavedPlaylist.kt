package com.qihe.clipflow.data.music

import androidx.annotation.Keep
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName

/**
 * 用户在音乐页手动添加的歌单 / 专辑。
 *
 * 只持久化展示所需的元数据，曲目在打开时现拉：把整张歌单（可能上千首）
 * 写进 DataStore 会让设置存储膨胀到 MB 级，且每次读偏好都要反序列化一遍。
 *
 * 与账号同步来的歌单分开存储——账号歌单由接口维护，用户只能给它加本地备注，
 * 不能删除或改名，否则下次同步就白改了。
 *
 * 所有字段都带 `@SerializedName` 并整体 `@Keep`：release 开启 R8 后字段会被
 * 重命名，一旦映射变化，旧 JSON 的 key 全部对不上，用户的歌单会被静默清空。
 */
@Keep
data class SavedPlaylist(
    @SerializedName("id") val id: Long = 0,
    @SerializedName("name") val name: String = "",
    @SerializedName("coverUrl") val coverUrl: String = "",
    @SerializedName("creator") val creator: String = "",
    @SerializedName("trackCount") val trackCount: Int = 0,
    @SerializedName("shareUrl") val shareUrl: String = "",
    /** 专辑与歌单走不同的接口，必须记住类型，否则专辑点开必然报「歌单不存在」。 */
    @SerializedName("isAlbum") val isAlbum: Boolean = false,
)

private val savedPlaylistGson = Gson()

/**
 * 反序列化手动歌单列表。
 *
 * 任何损坏数据都退回空列表，不影响页面打开。
 *
 * 所有字符串字段都要归一化：JSON 里写 `"name": null` 时 Gson 会把 null
 * 反射进这些非空属性，后续任何 `isNotBlank()` 都会抛 NPE，被外层
 * runCatching 吞掉后整份歌单都会退回空列表——正好是这条防线要防的静默清空。
 */
internal fun parseSavedPlaylists(raw: String?): List<SavedPlaylist> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        savedPlaylistGson.fromJson(raw, Array<SavedPlaylist>::class.java)
            ?.mapNotNull { it?.normalized() }
            ?.filter { it.id > 0 && it.name.isNotBlank() }
            .orEmpty()
    }.getOrDefault(emptyList())
}

/** 把可能为 null 的字符串字段补成空串，其余字段保持原值。 */
private fun SavedPlaylist.normalized(): SavedPlaylist? = runCatching {
    copy(
        name = name ?: "",
        coverUrl = coverUrl ?: "",
        creator = creator ?: "",
        shareUrl = shareUrl ?: "",
    )
}.getOrNull()

internal fun encodeSavedPlaylists(playlists: List<SavedPlaylist>): String =
    savedPlaylistGson.toJson(playlists)

/** 反序列化「歌单 id → 本地备注名」。 */
internal fun parsePlaylistAliases(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val type = object : com.google.gson.reflect.TypeToken<Map<String, String>>() {}.type
        savedPlaylistGson.fromJson<Map<String, String>>(raw, type)
            ?.filterValues { !it.isNullOrBlank() }
            .orEmpty()
    }.getOrDefault(emptyMap())
}

internal fun encodePlaylistAliases(aliases: Map<String, String>): String =
    savedPlaylistGson.toJson(aliases.filterValues { it.isNotBlank() })

/** 反序列化歌单显示顺序；损坏数据退回空列表（即默认顺序）。 */
internal fun parsePlaylistOrder(raw: String?): List<Long> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        savedPlaylistGson.fromJson(raw, Array<Long>::class.java)
            ?.filter { it != null && it > 0 }
            ?.toList()
            .orEmpty()
    }.getOrDefault(emptyList())
}

internal fun encodePlaylistOrder(order: List<Long>): String =
    savedPlaylistGson.toJson(order)
