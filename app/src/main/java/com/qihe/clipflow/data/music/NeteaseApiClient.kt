package com.qihe.clipflow.data.music

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.qihe.clipflow.util.AppHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

/**
 * 网易云官方 Web 接口客户端。
 *
 * 之前走第三方聚合网关（`api.bugpk.com`），但它无法登录、只给固定一档音质、
 * 也拿不到用户歌单。现在直接访问 `music.163.com` 的 `/api/` 端点：
 * 登录后带上 Cookie 即可读取账号歌单与更高码率音源。
 *
 * 这些端点对未登录请求同样开放，所以未登录时搜索、歌单、歌词仍可用，
 * 只是拿不到用户私有歌单，部分曲目也没有播放地址。
 */
class NeteaseApiClient(
    private val gson: Gson = Gson(),
) {

    // ==================== 搜索 ====================

    suspend fun search(keyword: String, limit: Int = 40, offset: Int = 0): Result<List<MusicTrack>> =
        io {
            // 用 cloudsearch/pc 而不是 /api/search/get：后者返回的 album 只有
            // picId、没有 picUrl，列表里的封面会全空。
            val json = getJson(
                "/api/cloudsearch/pc",
                mapOf(
                    "s" to keyword,
                    "type" to "1",
                    "limit" to limit.toString(),
                    "offset" to offset.toString(),
                ),
            )
            val songs = json.getAsJsonObject("result")?.getAsJsonArray("songs")
                ?: throw IOException("没有找到相关歌曲")
            songs.mapNotNull { item ->
                runCatching { gson.fromJson(item, NeteaseSong::class.java).toTrack() }.getOrNull()
            }.filter { it.id > 0 }
        }

    // ==================== 歌曲 ====================

    suspend fun songDetail(songId: Long): Result<MusicTrack> = io {
        val json = getJson("/api/song/detail", mapOf("ids" to "[$songId]"))
        val song = json.getAsJsonArray("songs")?.firstOrNull()
            ?: throw IOException("歌曲不存在或已下架")
        gson.fromJson(song, NeteaseSong::class.java).toTrack()
    }

    /**
     * 取播放直链。
     *
     * 新版 `/api/song/enhance/player/url/v1` 会按 `level` 返回对应码率，无版权时
     * 返回 `url: null` + `code: 404`；旧版接口忽略 level，只作为兜底。
     */
    suspend fun songUrl(songId: Long, quality: MusicQuality): Result<NeteaseSongUrl> = io {
        val v1 = runCatching {
            firstUrl(
                getJson(
                    "/api/song/enhance/player/url/v1",
                    mapOf("ids" to "[$songId]", "level" to quality.apiValue, "encodeType" to "mp3"),
                )
            )
        }.getOrNull()
        if (v1?.url.isNullOrBlank().not()) return@io v1!!

        val legacy = runCatching {
            firstUrl(
                getJson(
                    "/api/song/enhance/player/url",
                    mapOf("ids" to "[$songId]", "br" to quality.bitrate.toString()),
                )
            )
        }.getOrNull()
        if (legacy?.url.isNullOrBlank().not()) return@io legacy!!

        throw IOException("这首歌暂无可用音源（可能需要会员或已下架）")
    }

    private fun firstUrl(json: JsonObject): NeteaseSongUrl? =
        json.getAsJsonArray("data")?.firstOrNull()?.let {
            runCatching { gson.fromJson(it, NeteaseSongUrl::class.java) }.getOrNull()
        }

    // ==================== 歌词 ====================

    suspend fun lyric(songId: Long): Result<NeteaseLyric> = io {
        val json = getJson(
            "/api/song/lyric",
            mapOf("id" to songId.toString(), "lv" to "1", "tv" to "1", "rv" to "1", "kv" to "1"),
        )
        gson.fromJson(json, NeteaseLyric::class.java)
    }

    // ==================== 歌单 / 专辑 ====================

    suspend fun playlist(playlistId: Long): Result<MusicCollection> = io {
        // n 只影响内联返回的 tracks 数量；完整的曲目 id 列表在 trackIds 里，
        // 大歌单（实测有 1268 首的）必须靠它补齐，否则会被静默截断。
        val json = getJson(
            "/api/v6/playlist/detail",
            mapOf("id" to playlistId.toString(), "n" to "1000"),
        )
        val playlist = json.getAsJsonObject("playlist") ?: throw IOException("歌单不存在或不可见")
        val data = gson.fromJson(playlist, NeteasePlaylist::class.java)

        val inline = data.tracks.orEmpty().map { it.toTrack() }.filter { it.id > 0 }
        val orderedIds = playlist.getAsJsonArray("trackIds")
            ?.mapNotNull { runCatching { it.asJsonObject.get("id")?.asLong }.getOrNull() }
            .orEmpty()
            .filter { it > 0 }

        val tracks = when {
            orderedIds.isEmpty() -> inline
            // 内联 tracks 已足够时按 trackIds 的顺序排；不在 trackIds 里的条目
            // indexOf 会返回 -1，必须排到末尾而不是被 sortedBy 顶到最前。
            orderedIds.size <= inline.size -> sortByTrackIds(inline, orderedIds)
            else -> loadSongsByIds(orderedIds)
        }

        MusicCollection(
            id = data.id.takeIf { it > 0 } ?: playlistId,
            name = data.name.orEmpty().ifBlank { "歌单" },
            coverUrl = data.coverImgUrl.orEmpty().httpsUrl(),
            creator = data.creator?.nickname.orEmpty(),
            description = data.description.orEmpty(),
            trackCount = data.trackCount,
            tracks = tracks,
            type = MusicCollectionType.PLAYLIST,
            shareUrl = "https://music.163.com/playlist?id=$playlistId",
        )
    }

    /**
     * 按 id 批量取歌曲详情，保持传入顺序。
     *
     * `/api/song/detail` 的单次上限实测是 201 首（请求 300 只回 201，
     * 请求 1000 直接返回 0 首），所以按 200 分批——取 500 会静默丢掉一半。
     * 单批失败只丢那一段，不至于整张歌单打不开。
     */
    private fun loadSongsByIds(ids: List<Long>): List<MusicTrack> {
        if (ids.isEmpty()) return emptyList()
        val byId = LinkedHashMap<Long, MusicTrack>()
        ids.chunked(SONG_DETAIL_BATCH).forEach { chunk ->
            val json = runCatching {
                getJson("/api/song/detail", mapOf("ids" to chunk.joinToString(",", "[", "]")))
            }.getOrNull() ?: return@forEach
            json.getAsJsonArray("songs")?.forEach { element ->
                runCatching { gson.fromJson(element, NeteaseSong::class.java).toTrack() }
                    .getOrNull()
                    ?.takeIf { it.id > 0 }
                    ?.let { byId[it.id] = it }
            }
        }
        return ids.mapNotNull { byId[it] }
    }

    suspend fun album(albumId: Long): Result<MusicCollection> = io {
        val json = getJson("/api/album/$albumId", emptyMap())
        val album = json.getAsJsonObject("album") ?: throw IOException("专辑不存在")
        val songs = album.getAsJsonArray("songs")?.mapNotNull { item ->
            runCatching { gson.fromJson(item, NeteaseSong::class.java).toTrack() }.getOrNull()
        }.orEmpty()
        MusicCollection(
            id = album.get("id")?.asLong ?: albumId,
            name = album.get("name")?.asString.orEmpty().ifBlank { "专辑" },
            coverUrl = (album.get("picUrl")?.asString ?: album.get("blurPicUrl")?.asString)
                .orEmpty().httpsUrl(),
            creator = album.getAsJsonObject("artist")?.get("name")?.asString.orEmpty(),
            description = album.get("description")?.asString.orEmpty(),
            trackCount = songs.size,
            tracks = songs.filter { it.id > 0 },
            type = MusicCollectionType.ALBUM,
            shareUrl = "https://music.163.com/album?id=$albumId",
        )
    }

    /**
     * 账号歌单（自建 + 收藏），登录后才有。
     *
     * 只用 `/api/user/playlist`：它本身已同时返回自建与收藏歌单。
     * 之前额外请求的 `/api/user/subplaylist` 实测返回 404「接口未找到」。
     *
     * 接口用 `more` 标记是否还有下一页，所以必须翻页——只取第一页会让
     * 歌单很多的账号看不到后面的列表。
     */
    suspend fun userPlaylists(userId: Long, pageSize: Int = 100): Result<List<MusicCollection>> = io {
        val collected = mutableListOf<MusicCollection>()
        var offset = 0
        var page = 0
        // 上限 10 页（1000 个歌单）足以覆盖任何真实账号，同时防止接口
        // 异常时 `more` 恒为 true 导致死循环。
        while (page < MAX_PLAYLIST_PAGES) {
            val json = getJson(
                "/api/user/playlist",
                mapOf("uid" to userId.toString(), "limit" to pageSize.toString(), "offset" to offset.toString()),
            )
            val items = parsePlaylists(json)
            collected += items
            val more = json.get("more")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
            if (!more || items.isEmpty()) break
            offset += pageSize
            page++
        }
        collected.distinctBy { it.id }.filter { it.id > 0 }
    }

    private fun parsePlaylists(json: JsonObject): List<MusicCollection> =
        json.getAsJsonArray("playlist")?.mapNotNull { item ->
            runCatching {
                val data = gson.fromJson(item, NeteasePlaylist::class.java)
                MusicCollection(
                    id = data.id,
                    name = data.name.orEmpty().ifBlank { "歌单" },
                    coverUrl = data.coverImgUrl.orEmpty().httpsUrl(),
                    creator = data.creator?.nickname.orEmpty(),
                    description = data.description.orEmpty(),
                    trackCount = data.trackCount,
                    // 列表接口不返回曲目，点进去再拉详情。
                    tracks = emptyList(),
                    type = MusicCollectionType.USER_PLAYLIST,
                    shareUrl = "https://music.163.com/playlist?id=${data.id}",
                )
            }.getOrNull()
        }.orEmpty()

    // ==================== HTTP ====================

    private suspend fun <T> io(block: () -> T): Result<T> = withContext(Dispatchers.IO) {
        rethrowOnCancel(block)
    }

    private fun getJson(path: String, params: Map<String, String>): JsonObject {
        val query = params.entries.joinToString("&") { (key, value) ->
            "$key=" + URLEncoder.encode(value, "UTF-8")
        }
        val url = if (query.isEmpty()) "$BASE$path" else "$BASE$path?$query"
        val cookie = NeteaseSessionStore.cookie()
        val builder = Request.Builder()
            .url(url)
            .get()
            .addHeader("User-Agent", UA)
            .addHeader("Referer", REFERER)
            .addHeader("Accept", "application/json")
            // 未登录也要带基础 Cookie，否则部分端点会返回 -460 风控。
            .addHeader("Cookie", if (cookie.isBlank()) ANON_COOKIE else "$cookie; $ANON_COOKIE")

        return AppHttp.shared.newCall(builder.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("网易云接口不可用（HTTP ${response.code}）")
            }
            val json = runCatching { gson.fromJson(body, JsonObject::class.java) }.getOrNull()
                ?: throw IOException("网易云返回了无法解析的数据")
            val code = json.get("code")?.takeIf { it.isJsonPrimitive }?.asInt
            if (code != null && code != 200 && code != 0) {
                val message = json.get("message")?.asString ?: json.get("msg")?.asString
                throw IOException(message ?: "网易云接口返回错误（code=$code）")
            }
            json
        }
    }

    private companion object {
        /** `/api/song/detail` 单次请求的 id 上限（实测 201，取 200 留余量）。 */
        const val SONG_DETAIL_BATCH = 200

        /** 账号歌单最多翻 10 页（1000 个），防止 `more` 异常时死循环。 */
        const val MAX_PLAYLIST_PAGES = 10

        const val BASE = "https://music.163.com"
        const val REFERER = "https://music.163.com/"
        const val UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
        const val ANON_COOKIE = "os=android; appver=8.10.90; osver=14; deviceId=clipflow"
    }
}

/**
 * 按 trackIds 的顺序排列曲目。
 *
 * 不在 trackIds 里的条目（例如接口把下架曲目从 trackIds 移除了）必须排到末尾：
 * `indexOf` 返回 -1，直接 sortedBy 会把它们顶到列表最前面。
 */
internal fun sortByTrackIds(tracks: List<MusicTrack>, orderedIds: List<Long>): List<MusicTrack> {
    if (orderedIds.isEmpty()) return tracks
    val position = orderedIds.withIndex().associate { (index, id) -> id to index }
    return tracks.sortedBy { position[it.id] ?: Int.MAX_VALUE }
}
