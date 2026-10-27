package com.qihe.clipflow.data.music

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.qihe.clipflow.util.AppHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException

/**
 * QQ 音乐仓库。
 *
 * 上游 `/api/qqmusic` 目前不稳定：多数请求返回 `{"error":"API返回非JSON格式数据"}`
 * 或空响应（上游登录态失效）。因此这里做两件事：
 *  1. 按文档把参数组合都试一遍（url / type / name / 分页），提高命中率；
 *  2. 全部失败时抛出明确的「QQ 音乐接口暂不可用」，而不是笼统的解析失败——
 *     用户需要知道是平台侧问题，不是自己链接粘错了。
 */
class QqMusicRepository(
    private val gson: Gson = Gson(),
) {

    private companion object {
        const val BASE = "https://api.bugpk.com/api/qqmusic"
    }

    suspend fun songDetail(mid: String): Result<MusicTrack> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://y.qq.com/n/ryqq/songDetail/$mid"
            // 逐个尝试文档里列出的参数形态，返回第一个能解析出歌曲的结果。
            val attempts = listOf(
                listOf("url" to url, "type" to "song"),
                listOf("type" to "song", "name" to mid),
                listOf("url" to url),
            )
            val brief = firstParsedSong(attempts, expectedMid = mid)
                ?: throw IOException("QQ 音乐接口暂不可用，请改用网易云搜索")
            brief.toTrack()
        }
    }

    suspend fun search(keyword: String, limit: Int = 30): Result<List<MusicTrack>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val attempts = listOf(
                    listOf("type" to "search", "name" to keyword, "n" to "0", "page" to "1", "count" to limit.toString()),
                    listOf("type" to "search", "name" to keyword, "count" to limit.toString()),
                    listOf("type" to "search", "name" to keyword),
                )
                val songs = attempts.firstNotNullOfOrNull { parsedSongList(it) }
                    ?: throw IOException("QQ 音乐接口暂不可用，请改用网易云搜索")
                songs.map { it.toTrack() }
            }
        }

    /**
     * @param expectedMid 非空时只接受 mid 匹配的结果。
     *   上游的 `type=song&name=<mid>` 兜底查询可能返回任意搜索结果，
     *   不校验就会把一首完全无关的歌当成用户点的那首。
     */
    private fun firstParsedSong(
        attempts: List<List<Pair<String, String>>>,
        expectedMid: String? = null,
    ): QqSongBrief? {
        for (params in attempts) {
            val json = request(params) ?: continue
            // 可能是 {data:[...]} / {data:{songs:[...]}} / 直接一个对象。
            parsedSongListFrom(json)
                ?.firstOrNull { expectedMid == null || it.id == expectedMid }
                ?.let { return it }
            runCatching { gson.fromJson(json, QqSongBrief::class.java) }
                .getOrNull()
                ?.takeIf { it.id.isNotBlank() && (expectedMid == null || it.id == expectedMid) }
                ?.let { return it }
        }
        return null
    }

    private fun parsedSongList(params: List<Pair<String, String>>): List<QqSongBrief>? {
        val json = request(params) ?: return null
        return parsedSongListFrom(json)?.takeIf { it.isNotEmpty() }
    }

    private fun parsedSongListFrom(json: JsonElement): List<QqSongBrief>? {
        if (json.isJsonNull) return null
        if (json.isJsonArray) {
            return json.asJsonArray.mapNotNull { item ->
                runCatching { gson.fromJson(item, QqSongBrief::class.java) }.getOrNull()
            }.filter { it.id.isNotBlank() }
        }
        if (!json.isJsonObject) return null
        val obj = json.asJsonObject
        // 常见的几种包裹层级
        val candidates = listOf(
            obj.getAsJsonArray("data"),
            obj.getAsJsonObject("data")?.getAsJsonArray("list"),
            obj.getAsJsonObject("data")?.getAsJsonArray("songs"),
            obj.getAsJsonObject("data")?.getAsJsonObject("songlist")?.getAsJsonArray("list"),
            obj.getAsJsonArray("songs"),
            obj.getAsJsonArray("list"),
        )
        val array = candidates.firstOrNull { it != null } ?: return null
        return array.mapNotNull { item ->
            runCatching { gson.fromJson(item, QqSongBrief::class.java) }.getOrNull()
        }.filter { it.id.isNotBlank() }
    }

    /**
     * 发一次请求并解析成 Json。
     * 上游会在「业务失败」时仍返回 HTTP 200 + 错误 JSON，甚至有纯文本，所以这里
     * 只把「确实是 JSON」的响应当作候选，其余一律视为本次尝试失败。
     */
    private fun request(params: List<Pair<String, String>>): JsonElement? = runCatching {
        val query = params.joinToString("&") { (key, value) ->
            "$key=" + java.net.URLEncoder.encode(value, "UTF-8")
        }
        val request = Request.Builder()
            .url("$BASE?$query")
            .get()
            .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            .build()
        AppHttp.shared.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body?.string().orEmpty().trim()
            if (body.isEmpty() || !body.startsWith("{") && !body.startsWith("[")) return@use null
            val parsed = runCatching { gson.fromJson(body, JsonElement::class.java) }.getOrNull()
            // 上游的错误信封：{"error": "..."}，视为失败。
            if (parsed != null && parsed.isJsonObject) {
                val obj = parsed.asJsonObject
                if (obj.has("error") || obj.get("code")?.let { it.isJsonPrimitive && it.asInt < 0 } == true) {
                    return@use null
                }
            }
            parsed
        }
    }.getOrNull()
}

/**
 * QQ 曲目在本地用负 id 区间表示。
 *
 * UI 里所有的选中/已下载集合都是 `Set<Long>`，两个平台若共用正整数 id 空间会互相串。
 * 网易云的真实 id 恒为正数，所以 QQ 统一映射到负数，天然不冲突。
 */
internal fun QqSongBrief.toTrack(): MusicTrack = MusicTrack(
    id = -(id.hashCode().toLong().let { if (it < 0) -it else it }.coerceAtLeast(1L)),
    qqMid = id,
    name = displayName,
    artists = displayArtists,
    album = displayAlbum,
    coverUrl = coverUrl,
    durationMs = (interval ?: 0) * 1000L,
    platform = MusicPlatform.QQ,
)
