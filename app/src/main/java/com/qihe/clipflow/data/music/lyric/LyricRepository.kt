package com.qihe.clipflow.data.music.lyric

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.qihe.clipflow.data.music.QqLyricSource
import com.qihe.clipflow.data.music.rethrowOnCancel
import com.qihe.clipflow.util.AppHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * 逐字歌词获取链（按优先级）：
 * 1. AMLL TTML 词库 —— 唯一同时带逐字、翻译、音译、背景人声的来源；
 * 2. QQ 音乐同名歌曲的 QRC 逐字 —— 覆盖 TTML 没有的歌；
 * 3. 网易云 klyric（YRC 逐字）—— 再兜一层；
 * 4. 网易云 lrc / tlyric / romalrc（行级）。
 *
 * 每一级都可能未命中，所以顺序回退；只有全部失败才返回空歌词。
 */
class LyricRepository(
    private val gson: Gson = Gson(),
    private val qqSource: QqLyricSource = QqLyricSource(),
) {

    private companion object {
        const val TTML_BASE = "https://api.amll.dev/v1/lyrics/get"
    }

    data class Input(
        val songId: Long,
        val name: String,
        val artists: String,
        val durationMs: Long = 0L,
        val neteaseLrc: String? = null,
        val neteaseTranslation: String? = null,
        val neteaseRoman: String? = null,
        val neteaseWordLevel: String? = null,
    )

    suspend fun load(input: Input): LyricDocument = withContext(Dispatchers.IO) {
        // 1) AMLL TTML 词库
        fetchTtml(input.songId)?.let { return@withContext it }

        // 2) QQ 音乐同名歌曲的逐字歌词
        qqSource.fetchWordLevel(input.name, input.artists, input.durationMs)?.let { qrc ->
            return@withContext applyNeteaseExtras(qrc, input)
        }

        // 3) 网易云逐字（klyric）
        val klyric = input.neteaseWordLevel?.trim().orEmpty()
        if (klyric.isNotEmpty()) {
            val yrc = LrcLyricParser.parseYrc(klyric)
            if (!yrc.isEmpty) {
                return@withContext LrcLyricParser.mergeTranslation(yrc, input.neteaseTranslation)
            }
        }

        // 4) 行级 LRC + 翻译 + 音译
        val base = LrcLyricParser.parseLrc(input.neteaseLrc)
        if (base.isEmpty) return@withContext LyricDocument.EMPTY
        val withTranslation = LrcLyricParser.mergeTranslation(base, input.neteaseTranslation)
        LrcLyricParser.mergeRoman(withTranslation, input.neteaseRoman)
    }

    /**
     * QQ 的 QRC 只带原文，翻译/音译仍要用网易云的。
     * 这里把网易云的 tlyric/romalrc 按时间戳贴到 QRC 行上。
     */
    private fun applyNeteaseExtras(document: LyricDocument, input: Input): LyricDocument {
        var result = document
        if (!input.neteaseTranslation.isNullOrBlank()) {
            result = LrcLyricParser.mergeTranslation(result, input.neteaseTranslation)
        }
        if (!input.neteaseRoman.isNullOrBlank()) {
            result = LrcLyricParser.mergeRoman(result, input.neteaseRoman)
        }
        return result
    }

    /** 只要 TTML 命中就返回，未命中返回 null 交给下一级。 */
    private fun fetchTtml(songId: Long): LyricDocument? = rethrowOnCancel {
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
        // 必须固定 locale：某些语言的数字不是 ASCII，会让 LRC 时间戳失效。
        return String.format(java.util.Locale.US, "%02d:%02d.%02d", minutes, seconds, centis)
    }
}
