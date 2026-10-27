package com.qihe.clipflow.data.music

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.qihe.clipflow.data.music.lyric.QrcCipher
import com.qihe.clipflow.data.music.lyric.QrcLyricParser
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.util.AppHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

/**
 * QQ 音乐逐字歌词来源。
 *
 * 网易云自身的逐字歌词（klyric/YRC）覆盖率有限，而 QQ 音乐对同一首歌通常有
 * 完整的 QRC 逐字歌词。这里按「歌名 + 歌手」在 QQ 音乐搜索，挑一条最匹配的，
 * 再取它的 QRC 并解密。
 *
 * 只取歌词，不取音源：音源版权与播放链路仍走网易云。
 */
class QqLyricSource(
    private val gson: Gson = Gson(),
) {

    private companion object {
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36"
        const val REFERER = "https://y.qq.com/"
    }

    /** 命中则返回逐字歌词，未命中返回 null。 */
    suspend fun fetchWordLevel(name: String, artists: String, durationMs: Long = 0L):
        LyricDocument? = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            val keyword = buildString {
                append(name)
                val mainArtist = artists.split('/', '、', '&', ',').firstOrNull()?.trim().orEmpty()
                if (mainArtist.isNotBlank()) {
                    append(' ')
                    append(mainArtist)
                }
            }.trim()
            if (keyword.isBlank()) return@rethrowOnCancel null

            val candidates = searchSongs(keyword)
            if (candidates.isEmpty()) return@rethrowOnCancel null
            val best = pickBest(candidates, name, artists, durationMs) ?: return@rethrowOnCancel null
            val qrc = fetchQrc(best.mid, best.songId) ?: return@rethrowOnCancel null
            QrcLyricParser.parse(qrc).takeIf { !it.isEmpty }
        }.getOrNull()
    }

    internal data class QqCandidate(
        val mid: String,
        val songId: Long,
        val title: String,
        val singers: String,
        val intervalSeconds: Int,
    )

    /** 搜索并解析出候选列表；上游不可用时返回空列表而不是抛错。 */
    internal fun searchSongs(keyword: String): List<QqCandidate> = runCatching {
        val url = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp" +
            "?w=${URLEncoder.encode(keyword, "UTF-8")}&format=json&n=8&p=1"
        val body = httpGet(url) ?: return emptyList()
        // 该接口返回 JSONP 包裹或裸 JSON 两种情况。
        val json = normalizeJson(body) ?: return emptyList()
        val list = json.getAsJsonObject("data")
            ?.getAsJsonObject("song")
            ?.getAsJsonArray("list")
            ?: return emptyList()
        list.mapNotNull { element ->
            runCatching {
                val obj = element.asJsonObject
                QqCandidate(
                    mid = obj.get("songmid")?.asString.orEmpty(),
                    songId = obj.get("songid")?.asLong ?: 0L,
                    title = obj.get("songname")?.asString.orEmpty(),
                    singers = obj.getAsJsonArray("singer")
                        ?.mapNotNull { it.asJsonObject.get("name")?.asString }
                        ?.joinToString("/")
                        .orEmpty(),
                    intervalSeconds = obj.get("interval")?.asInt ?: 0,
                )
            }.getOrNull()
        }.filter { it.mid.isNotBlank() }
    }.getOrDefault(emptyList())

    /** 取 QRC 明文 XML。 */
    internal fun fetchQrc(mid: String, songId: Long): String? = runCatching {
        val payload = JsonObject().apply {
            add("comm", JsonObject().apply {
                addProperty("ct", 11)
                addProperty("cv", "1003006")
                addProperty("v", "1003006")
                addProperty("uin", "0")
            })
            add("req", JsonObject().apply {
                addProperty("module", "music.musichallSong.PlayLyricInfo")
                addProperty("method", "GetPlayLyricInfo")
                add("param", JsonObject().apply {
                    addProperty("songMID", mid)
                    addProperty("songID", songId)
                    addProperty("format", 1)
                    addProperty("qrc", 1)
                    addProperty("trans", 0)
                    addProperty("roma", 0)
                })
            })
        }.toString()

        val request = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .addHeader("Referer", REFERER)
            .addHeader("User-Agent", UA)
            .build()
        val body = AppHttp.shared.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string().orEmpty()
        }
        if (body.isBlank()) return null
        val json = runCatching { gson.fromJson(body, JsonObject::class.java) }.getOrNull() ?: return null
        val lyric = json.getAsJsonObject("req")
            ?.getAsJsonObject("data")
            ?.get("lyric")?.asString
            ?.takeIf { it.isNotBlank() }
            ?: return null
        QrcCipher.decrypt(lyric)
    }.getOrNull()

    /**
     * 挑选最匹配的候选。
     *
     * 搜索会返回同名翻唱、Live 版、伴奏版，必须按歌名归一化后比较，
     * 并优先选时长接近的（相差 5 秒以内），避免把别人的歌词贴到这首歌上。
     */
    internal fun pickBest(
        candidates: List<QqCandidate>,
        name: String,
        artists: String,
        durationMs: Long,
    ): QqCandidate? {
        val targetName = normalizeTitle(name)
        if (targetName.isEmpty()) return null
        val targetArtist = artists.split('/', '、', '&', ',').firstOrNull()?.trim().orEmpty()

        val scored = candidates.mapNotNull { candidate ->
            val candidateName = normalizeTitle(candidate.title)
            if (candidateName != targetName) return@mapNotNull null
            var score = 100
            // 歌手匹配加分，不匹配也不直接淘汰（合唱版歌手列表常与网易云不同）。
            if (targetArtist.isNotBlank() && candidate.singers.contains(targetArtist, ignoreCase = true)) {
                score += 30
            }
            val candidateMs = candidate.intervalSeconds * 1000L
            if (durationMs > 0 && candidateMs > 0) {
                val delta = kotlin.math.abs(candidateMs - durationMs)
                score += when {
                    delta <= 3_000 -> 60
                    delta <= 8_000 -> 30
                    delta <= 20_000 -> 0
                    else -> -40
                }
            }
            candidate to score
        }
        return scored.maxByOrNull { it.second }?.first
    }

    /** 去掉括号内的版本标记与空白，只保留主标题。 */
    internal fun normalizeTitle(raw: String): String = raw
        .replace(Regex("""[（(\[【].*?[）)\]】]"""), "")
        .replace(Regex("""\s+"""), "")
        .trim()
        .lowercase()

    private fun httpGet(url: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .get()
            .addHeader("Referer", REFERER)
            .addHeader("User-Agent", UA)
            .build()
        AppHttp.shared.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            response.body?.string().orEmpty()
        }
    }.getOrNull()

    private fun normalizeJson(body: String): JsonObject? {
        val trimmed = body.trim()
        if (trimmed.startsWith("{")) {
            return runCatching { gson.fromJson(trimmed, JsonObject::class.java) }.getOrNull()
        }
        // JSONP: callback({...})
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return runCatching {
            gson.fromJson(trimmed.substring(start, end + 1), JsonObject::class.java)
        }.getOrNull()
    }
}
