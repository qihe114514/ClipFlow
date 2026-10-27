package com.qihe.clipflow.data.music.lyric

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.qihe.clipflow.util.AppHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException

/** AMLL TTML 词库返回结构（https://api.amll.dev/v1/lyrics/get）。 */
private data class TtmlEnvelope(
    val status: Int = 0,
    val data: TtmlPayload? = null,
)

private data class TtmlPayload(
    val lyrics: String? = null,
    val musicNames: List<String>? = null,
    val artistNames: List<String>? = null,
)

/**
 * 逐字歌词获取链：
 * 1. AMLL TTML 词库（CC0 数据 / MIT 接口）—— 唯一带完整逐字 + 翻译 + 音译的来源；
 * 2. 网易云 klyric（YRC 逐字，命中率较低）；
 * 3. 网易云 lrc / tlyric（行级，保证有歌词可看）。
 *
 * TTML 词库按网易云歌曲 id 索引，命中率高但覆盖不全，所以三级回退是必要的。
 */
class LyricRepository(
    private val gson: Gson = Gson(),
) {

    private companion object {
        const val TTML_BASE = "https://api.amll.dev/v1/lyrics/get"
    }

    suspend fun load(
        songId: Long,
        neteaseLrc: String?,
        neteaseTranslation: String?,
        neteaseRoman: String?,
        neteaseWordLevel: String?,
    ): LyricDocument = withContext(Dispatchers.IO) {
        // 1) AMLL TTML 词库
        fetchTtml(songId)?.let { return@withContext it }

        // 2) 网易云逐字（klyric）
        val klyric = neteaseWordLevel?.trim().orEmpty()
        if (klyric.isNotEmpty()) {
            val yrc = LrcLyricParser.parseYrc(klyric)
            if (!yrc.isEmpty) {
                return@withContext LrcLyricParser.mergeTranslation(yrc, neteaseTranslation)
            }
        }

        // 3) 行级 LRC + 翻译 + 音译
        val base = LrcLyricParser.parseLrc(neteaseLrc)
        if (base.isEmpty) return@withContext LyricDocument.EMPTY
        val withTranslation = LrcLyricParser.mergeTranslation(base, neteaseTranslation)
        LrcLyricParser.mergeRoman(withTranslation, neteaseRoman)
    }

    /** 只要 TTML 命中就返回，未命中返回 null 交给下一级。 */
    private fun fetchTtml(songId: Long): LyricDocument? = runCatching {
        val request = Request.Builder()
            .url("$TTML_BASE?ncmMusicId=$songId")
            .get()
            .addHeader("User-Agent", "ClipFlow/Android")
            .addHeader("Accept", "application/json")
            .build()
        AppHttp.shared.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return@use null
            val parsed = gson.fromJson(body, JsonObject::class.java)
            if (parsed?.get("status")?.asInt != 200) return@use null
            val lyrics = parsed.getAsJsonObject("data")?.get("lyrics")?.asString ?: return@use null
            TtmlLyricParser.parse(lyrics).takeIf { !it.isEmpty }
        }
    }.getOrNull()

    /** 单独取 TTML 原文，供导出 .lrc/.ttml 文件时使用。 */
    suspend fun fetchTtmlRaw(songId: Long): String? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("$TTML_BASE?ncmMusicId=$songId")
                .get()
                .addHeader("User-Agent", "ClipFlow/Android")
                .build()
            AppHttp.shared.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                val body = response.body?.string().orEmpty()
                val parsed = gson.fromJson(body, JsonObject::class.java)
                if (parsed?.get("status")?.asInt != 200) return@runCatching null
                parsed.getAsJsonObject("data")?.get("lyrics")?.asString
            }
        }.getOrNull()
    }
}

/**
 * 把内部逐字歌词序列化成 LRC。
 *
 * - [toLrc] 默认输出增强型 A2 逐字标签；`includeWordTags = false` 时退化为纯行级 LRC，
 *   用于写进音频的 USLT 标签——不少播放器会把 `<00:01.00>` 原样显示成歌词文字。
 * - [toInlineLrc] 输出「每字前一个时间戳」的内联形态，供边车 .lrc 使用。
 */
object LyricSerializer {

    fun toLrc(
        doc: LyricDocument,
        includeTranslation: Boolean = true,
        includeWordTags: Boolean = true,
    ): String {
        if (doc.isEmpty) return ""
        return buildString {
            doc.lines.forEach { line ->
                if (line.isBackground) return@forEach
                append(formatTime(line.startMs))
                if (includeWordTags && line.isWordLevel) {
                    line.words.forEach { word ->
                        append("<")
                        append(formatTimestamp(word.startMs))
                        append(">")
                        append(word.text)
                    }
                } else {
                    append(line.text)
                }
                append('\n')
                if (includeTranslation && line.translated.isNotBlank()) {
                    append(formatTime(line.startMs))
                    append(line.translated)
                    append('\n')
                }
            }
        }.trimEnd()
    }

    /** 逐字时间戳的内联 LRC，部分播放器（以及本项目自研解析器）可直接识别。 */
    fun toInlineLrc(doc: LyricDocument): String {
        if (doc.isEmpty) return ""
        return buildString {
            doc.lines.forEach { line ->
                if (line.isBackground) return@forEach
                if (line.isWordLevel) {
                    line.words.forEach { word ->
                        append(formatTime(word.startMs))
                        append(word.text)
                    }
                } else {
                    append(formatTime(line.startMs))
                    append(line.text)
                }
                append('\n')
            }
        }.trimEnd()
    }

    /** `[mm:ss.cc]`，用于整行时间标签。 */
    internal fun formatTime(ms: Long): String = "[${formatTimestamp(ms)}]"

    /** `mm:ss.cc`，用于 A2 的 `<...>` 逐字标签。 */
    internal fun formatTimestamp(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalSeconds = clamped / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val centis = (clamped % 1000) / 10
        return "%02d:%02d.%02d".format(minutes, seconds, centis)
    }
}

class LyricException(message: String) : IOException(message)
