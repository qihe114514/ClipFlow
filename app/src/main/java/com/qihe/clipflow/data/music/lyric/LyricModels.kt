package com.qihe.clipflow.data.music.lyric

/**
 * 与 AMLL 的数据结构对齐的逐字歌词模型：
 * LyricLine 由若干带起止时间的 LyricWord 组成，翻译/音译单独挂在行上。
 */
data class LyricWord(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val words: List<LyricWord>,
    val translated: String = "",
    val roman: String = "",
    /** 是否为背景和声行（AMLL 里以更小的字号展示）。 */
    val isBackground: Boolean = false,
    /** 是否为对唱行（不同 agent）。 */
    val isDuet: Boolean = false,
) {
    val text: String get() = words.joinToString("") { it.text }
    val hasTranslation: Boolean get() = translated.isNotBlank()

    /** 逐字的时间轴是否真的有细分（否则退回整行高亮）。 */
    val isWordLevel: Boolean
        get() = words.size > 1 && words.any { it.endMs - it.startMs > 0 && it.text.isNotBlank() }
}

data class LyricDocument(
    val lines: List<LyricLine>,
    /** 歌词来源，用于在播放器里标注（TTML 词库 / 逐字 / 行级）。 */
    val source: LyricSource = LyricSource.PLAIN_LRC,
) {
    val isEmpty: Boolean get() = lines.isEmpty()
    val isWordLevel: Boolean get() = lines.any { it.isWordLevel }

    companion object {
        val EMPTY = LyricDocument(emptyList(), LyricSource.NONE)
    }
}

enum class LyricSource(val label: String) {
    TTML("逐字 · AMLL 词库"),
    QQ_QRC("逐字 · QQ 音乐"),
    NET_EASE_YRC("逐字 · 网易云"),
    ENHANCED_LRC("逐字 · LRC A2"),
    PLAIN_LRC("行级歌词"),
    NONE("无歌词"),
}

fun LyricDocument.findLineIndexAt(positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var low = 0
    var high = lines.lastIndex
    var result = -1
    while (low <= high) {
        val mid = (low + high) / 2
        val line = lines[mid]
        if (line.startMs <= positionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}
