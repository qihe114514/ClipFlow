package com.qihe.clipflow.data.music.lyric

/**
 * QQ 音乐 QRC 逐字歌词解析。
 *
 * 明文结构（解密后）：
 * ```xml
 * <QrcInfos><LyricInfo><Lyric_1 LyricType="1" LyricContent="[行开始,行时长]字(字开始,字时长)字(...)"/>
 * </LyricInfo></QrcInfos>
 * ```
 * 与网易云 YRC 相反，QRC 是「文本在前、时间戳在后」：
 * `(start,dur)` 修饰的是紧挨在它前面的那段文本，时间均为绝对毫秒。
 */
object QrcLyricParser {

    private val contentPattern = Regex("""LyricContent="([\s\S]*?)"""", RegexOption.IGNORE_CASE)
    private val linePattern = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val wordPattern = Regex("""\((\d+),(\d+)\)""")

    private const val FALLBACK_LINE_MS = 6_000L

    /** 从解密后的 XML（或已经是纯 QRC 文本）中解析逐字歌词。 */
    fun parse(raw: String?): LyricDocument {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return LyricDocument.EMPTY
        val body = extractContent(text)
        if (body.isEmpty()) return LyricDocument.EMPTY

        val lines = mutableListOf<LyricLine>()
        for (line in body.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val header = linePattern.find(trimmed) ?: continue
            val lineStart = header.groupValues[1].toLongOrNull() ?: continue
            val lineDuration = header.groupValues[2].toLongOrNull() ?: 0L
            val payload = header.groupValues[3]
            val lineEnd = (lineStart + lineDuration).coerceAtLeast(lineStart)

            val matches = wordPattern.findAll(payload).toList()
            if (matches.isEmpty()) {
                val plain = payload.trim()
                if (plain.isNotEmpty()) {
                    lines += LyricLine(
                        startMs = lineStart,
                        endMs = if (lineDuration > 0) lineEnd else lineStart + FALLBACK_LINE_MS,
                        words = listOf(LyricWord(lineStart, lineEnd, plain)),
                    )
                }
                continue
            }

            val words = mutableListOf<LyricWord>()
            var cursor = 0
            matches.forEachIndexed { index, match ->
                val wordStart = match.groupValues[1].toLongOrNull() ?: return@forEachIndexed
                val wordDuration = match.groupValues[2].toLongOrNull() ?: 0L
                // 时间戳修饰的是它前面的文本。
                val wordText = payload.substring(cursor.coerceAtMost(match.range.first), match.range.first)
                cursor = match.range.last + 1
                if (wordText.isNotEmpty()) {
                    val end = if (wordDuration > 0) wordStart + wordDuration else
                        matches.getOrNull(index + 1)?.groupValues?.get(1)?.toLongOrNull() ?: lineEnd
                    words += LyricWord(wordStart, end.coerceAtLeast(wordStart), wordText)
                }
            }
            // 末尾没有时间戳的残余文本挂到行尾。
            if (cursor < payload.length) {
                val tail = payload.substring(cursor)
                if (tail.isNotEmpty() && words.isNotEmpty()) {
                    val last = words.last()
                    words[words.lastIndex] = last.copy(text = last.text + tail)
                }
            }
            if (words.isNotEmpty()) {
                lines += LyricLine(
                    startMs = words.first().startMs,
                    endMs = maxOf(words.last().endMs, lineEnd),
                    words = words,
                )
            }
        }
        return if (lines.isEmpty()) {
            LyricDocument.EMPTY
        } else {
            LyricDocument(lines.sortedBy { it.startMs }, LyricSource.QQ_QRC)
        }
    }

    /** XML 里的 LyricContent 是转义过的属性值；纯文本输入原样返回。 */
    internal fun extractContent(raw: String): String {
        val match = contentPattern.find(raw)
        val content = if (match != null) match.groupValues[1] else raw
        return content
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
            .trim()
    }
}
