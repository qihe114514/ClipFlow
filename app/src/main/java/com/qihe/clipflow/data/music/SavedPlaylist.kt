package com.qihe.clipflow.data.music

import com.google.gson.Gson

/**
 * 用户在音乐页手动添加的歌单。
 *
 * 只持久化展示所需的元数据，曲目在打开时现拉：把整张歌单（可能上千首）
 * 写进 DataStore 会让设置存储膨胀到 MB 级，且每次读偏好都要反序列化一遍。
 *
 * 与账号同步来的歌单分开存储——账号歌单由接口维护，用户只能给它加本地备注，
 * 不能删除或改名，否则下次同步就白改了。
 */
data class SavedPlaylist(
    val id: Long,
    val name: String,
    val coverUrl: String = "",
    val creator: String = "",
    val trackCount: Int = 0,
    val shareUrl: String = "",
)

private val savedPlaylistGson = Gson()

/** 反序列化手动歌单列表；任何损坏数据都退回空列表，不影响页面打开。 */
internal fun parseSavedPlaylists(raw: String?): List<SavedPlaylist> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        savedPlaylistGson.fromJson(raw, Array<SavedPlaylist>::class.java)
            ?.filter { it != null && it.id > 0 }
            ?.toList()
            .orEmpty()
    }.getOrDefault(emptyList())
}

internal fun encodeSavedPlaylists(playlists: List<SavedPlaylist>): String =
    savedPlaylistGson.toJson(playlists)

/** 反序列化「歌单 id → 本地备注名」。 */
internal fun parsePlaylistAliases(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val type = object : com.google.gson.reflect.TypeToken<Map<String, String>>() {}.type
        savedPlaylistGson.fromJson<Map<String, String>>(raw, type)
            ?.filterValues { it.isNotBlank() }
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
