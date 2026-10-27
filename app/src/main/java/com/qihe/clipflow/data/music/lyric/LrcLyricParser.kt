package com.qihe.clipflow.data.music.lyric

import kotlin.math.abs

/**
 * LRC 家族解析：
 * - 普通 LRC：`[00:12.34]歌词`
 * - 增强 LRC (A2)：`[00:12.34]<00:12.34>逐<00:12.60>字`
 * - 网易云 YRC：`[12034,300](12034,80,0)逐(12114,90,0)字`
 * - 逐字内联（LDDC VERBATIMLRC）：`[00:00.491]词[00:00.528]：[00:00.565]Ayase`
 */
object LrcLyricParser {

    private val metaPattern = Regex("""^\[(ti|ar|al|by|offset|length|kana):(.*)]$""", RegexOption.IGNORE_CASE)
    private val offsetPattern = Regex("""^\[offset:\s*([+-]?\d+)]$""", RegexOption.IGNORE_CASE)

    // 小数部分可选：`[01:23]歌词` 也是合法的 LRC 行。
    private val timeTagPattern = Regex("""\[(\d{1,2}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val a2TagPattern = Regex("""<(\d{1,2}):(\d{1,2})(?:[.:](\d{1,3}))?>""")
    private val yrcLinePattern = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val yrcWordPattern = Regex("""\((\d+),(\d+),\d+\)""")

    /** 一行歌词最多持续多久（没有下一行时用于估算结束时间）。 */
    private const val FALLBACK_LINE_MS = 6_000L

    /** 解析普通 / 增强 / 逐字内联 LRC。 */
    fun parseLrc(raw: String?): LyricDocument {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return LyricDocument.EMPTY

        var offsetMs = 0L
        val entries = mutableListOf<Pair<Long, String>>()

        for (line in text.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            offsetPattern.find(trimmed)?.let { match ->
                offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            if (metaPattern.matches(trimmed)) continue

            val tags = timeTagPattern.findAll(trimmed).toList()
            if (tags.isEmpty()) continue

            // 两种形态要区分开：
            //   `[00:10.00][00:20.00]同一句`   → 标签都聚在行首，正文在最后一个标签之后
            //   `[00:10.00]字[00:10.50]字`      → 标签与文字交错，整行都是正文
            val contiguousPrefix = tags.withIndex().all { (index, tag) ->
                index == 0 || tags[index - 1].range.last + 1 == tag.range.first
            }
            if (contiguousPrefix) {
                val content = trimmed.substring(tags.last().range.last + 1)
                tags.forEach { tag -> entries += tag.toMillis() to content }
            } else {
                entries += tags.first().toMillis() to trimmed
            }
        }

        if (entries.isEmpty()) return LyricDocument.EMPTY

        val sorted = entries.sortedBy { it.first }
        val usesA2 = sorted.any { a2TagPattern.containsMatchIn(it.second) }
        val usesInline = !usesA2 && sorted.any { (_, content) ->
            // 内联逐字：正文里还有至少两个 `[mm:ss.xx]` 时间标签。
            timeTagPattern.findAll(content).count() >= 2
        }

        val lines = sorted.mapIndexedNotNull { index, (startMs, content) ->
            val nextStart = sorted.getOrNull(index + 1)?.first
            val endMs = (nextStart ?: (startMs + FALLBACK_LINE_MS)).coerceAtLeast(startMs)
            val adjustedStart = (startMs - offsetMs).coerceAtLeast(0L)
            val adjustedEnd = (endMs - offsetMs).coerceAtLeast(adjustedStart)
            when {
                usesA2 -> buildSegmentedLine(adjustedStart, adjustedEnd, content, a2TagPattern, offsetMs)
                usesInline -> buildSegmentedLine(adjustedStart, adjustedEnd, content, timeTagPattern, offsetMs)
                else -> {
                    val plain = content.trim()
                    if (plain.isEmpty()) {
                        null
                    } else {
                        LyricLine(
                            startMs = adjustedStart,
                            endMs = adjustedEnd,
                            words = listOf(LyricWord(adjustedStart, adjustedEnd, plain)),
                        )
                    }
                }
            }
        }

        val source = when {
            usesA2 || usesInline -> LyricSource.ENHANCED_LRC
            else -> LyricSource.PLAIN_LRC
        }
        return if (lines.isEmpty()) LyricDocument.EMPTY else LyricDocument(lines, source)
    }

    /** 同一行内按标签把文本切成带时间的片段（A2 与内联逐字共用）。 */
    private fun buildSegmentedLine(
        startMs: Long,
        endMs: Long,
        content: String,
        pattern: Regex,
        offsetMs: Long,
    ): LyricLine {
        val matches = pattern.findAll(content).toList()
        val words = mutableListOf<LyricWord>()
        matches.forEachIndexed { index, match ->
            val wordStart = (match.toMillis() - offsetMs).coerceAtLeast(0L)
            val nextMatch = matches.getOrNull(index + 1)
            val wordEnd = nextMatch?.let { (it.toMillis() - offsetMs).coerceAtLeast(0L) } ?: endMs
            val textStart = match.range.last + 1
            val textEnd = nextMatch?.range?.first ?: content.length
            val wordText = content.substring(textStart.coerceAtMost(textEnd), textEnd)
            if (wordText.isNotEmpty()) {
                words += LyricWord(wordStart, wordEnd.coerceAtLeast(wordStart), wordText)
            }
        }
        return if (words.isEmpty()) {
            LyricLine(startMs, endMs, listOf(LyricWord(startMs, endMs, stripTags(content).ifBlank { " " })))
        } else {
            LyricLine(
                startMs = words.first().startMs,
                endMs = maxOf(words.last().endMs, endMs),
                words = words,
            )
        }
    }

    /** 网易云 YRC：`[行开始,行时长](字开始,字时长,0)字...` */
    fun parseYrc(raw: String?): LyricDocument {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return LyricDocument.EMPTY

        val lines = mutableListOf<LyricLine>()
        for (line in text.lines()) {
            val header = yrcLinePattern.find(line.trim()) ?: continue
            val lineStart = header.groupValues[1].toLongOrNull() ?: continue
            val lineDuration = header.groupValues[2].toLongOrNull() ?: 0L
            val payload = header.groupValues[3]

            val wordMatches = yrcWordPattern.findAll(payload).toList()
            if (wordMatches.isEmpty()) {
                val plain = payload.trim()
                if (plain.isNotEmpty()) {
                    lines += LyricLine(
                        lineStart,
                        lineStart + lineDuration.coerceAtLeast(FALLBACK_LINE_MS),
                        listOf(LyricWord(lineStart, lineStart + lineDuration, plain)),
                    )
                }
                continue
            }
            val words = mutableListOf<LyricWord>()
            wordMatches.forEachIndexed { index, match ->
                val wordStart = match.groupValues[1].toLongOrNull() ?: return@forEachIndexed
                val wordDuration = match.groupValues[2].toLongOrNull() ?: 0L
                val textStart = match.range.last + 1
                val textEnd = wordMatches.getOrNull(index + 1)?.range?.first ?: payload.length
                val wordText = payload.substring(textStart.coerceAtMost(textEnd), textEnd)
                if (wordText.isNotEmpty()) {
                    words += LyricWord(wordStart, wordStart + wordDuration, wordText)
                }
            }
            if (words.isNotEmpty()) {
                lines += LyricLine(
                    startMs = words.first().startMs,
                    endMs = maxOf(words.last().endMs, lineStart + lineDuration),
                    words = words,
                )
            }
        }
        return if (lines.isEmpty()) {
            LyricDocument.EMPTY
        } else {
            LyricDocument(lines.sortedBy { it.startMs }, LyricSource.NET_EASE_YRC)
        }
    }

    /** 去掉所有方括号/尖括号时间标签，用于行级展示。 */
    internal fun stripTags(content: String): String =
        content.replace(a2TagPattern, "").replace(timeTagPattern, "").trim()

    private fun MatchResult.toMillis(): Long {
        val minutes = groupValues[1].toLongOrNull() ?: 0L
        val seconds = groupValues[2].toLongOrNull() ?: 0L
        val fractionRaw = groupValues[3]
        val fraction = when (fractionRaw.length) {
            0 -> 0L
            1 -> fractionRaw.toLongOrNull()?.times(100) ?: 0L
            2 -> fractionRaw.toLongOrNull()?.times(10) ?: 0L
            else -> fractionRaw.take(3).toLongOrNull() ?: 0L
        }
        return minutes * 60_000 + seconds * 1_000 + fraction
    }

    /**
     * 把翻译（tlyric）按时间戳合并进主歌词行。
     * 时间戳不必完全一致，允许 500ms 内的偏差。
     */
    fun mergeTranslation(main: LyricDocument, translationLrc: String?): LyricDocument {
        if (main.isEmpty) return main
        val translation = translationLrc?.trim().orEmpty()
        if (translation.isEmpty()) return main

        val timed = mutableListOf<Pair<Long, String>>()
        for (line in translation.lines()) {
            val tags = timeTagPattern.findAll(line).toList()
            if (tags.isEmpty()) continue
            val content = line.substring(tags.last().range.last + 1).trim()
            if (content.isEmpty()) continue
            timed += tags.first().toMillis() to content
        }
        if (timed.isEmpty()) return main

        val merged = main.lines.map { lyricLine ->
            val match = timed.minByOrNull { abs(it.first - lyricLine.startMs) }
                ?.takeIf { abs(it.first - lyricLine.startMs) <= 500 }
            if (match != null) lyricLine.copy(translated = match.second) else lyricLine
        }
        return main.copy(lines = merged)
    }

    /** 音译（romalrc）合并，规则与翻译一致，但写进 roman 字段。 */
    fun mergeRoman(main: LyricDocument, romanLrc: String?): LyricDocument {
        if (main.isEmpty) return main
        val roman = romanLrc?.trim().orEmpty()
        if (roman.isEmpty()) return main

        val timed = mutableListOf<Pair<Long, String>>()
        for (line in roman.lines()) {
            val tags = timeTagPattern.findAll(line).toList()
            if (tags.isEmpty()) continue
            val content = line.substring(tags.last().range.last + 1).trim()
            if (content.isEmpty()) continue
            timed += tags.first().toMillis() to content
        }
        if (timed.isEmpty()) return main

        val merged = main.lines.map { lyricLine ->
            val match = timed.minByOrNull { abs(it.first - lyricLine.startMs) }
                ?.takeIf { abs(it.first - lyricLine.startMs) <= 500 }
            if (match != null) lyricLine.copy(roman = match.second) else lyricLine
        }
        return main.copy(lines = merged)
    }
}
