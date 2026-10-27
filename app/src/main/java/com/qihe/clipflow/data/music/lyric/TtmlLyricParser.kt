package com.qihe.clipflow.data.music.lyric

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Apple Music 风格 TTML 歌词解析。
 *
 * 结构（来自 amll-ttml-db）：
 * ```
 * <p begin="00:29.231" end="00:32.723" ttm:agent="v1">
 *   <span begin="00:29.231" end="00:29.692">故</span>...
 *   <span ttm:role="x-translation" xml:lang="zh-CN">故事的小黄花</span>
 *   <span ttm:role="x-roman">gu shi de xiao huang hua</span>
 * </p>
 * ```
 * 背景和声用 `ttm:role="x-bg"` 的嵌套 span 表示。
 */
object TtmlLyricParser {

    private const val NS_TTML = "http://www.w3.org/ns/ttml"
    private const val NS_TTM = "http://www.w3.org/ns/ttml#metadata"
    private const val ROLE_TRANSLATION = "x-translation"
    private const val ROLE_ROMAN = "x-roman"
    private const val ROLE_BG = "x-bg"

    fun parse(xml: String?): LyricDocument {
        val source = xml?.trim().orEmpty()
        if (source.isEmpty()) return LyricDocument.EMPTY

        val document = runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
                // 歌词来自网络，禁用 DTD 与外部实体，避免 XXE。
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            }
            factory.newDocumentBuilder()
                .parse(ByteArrayInputStream(source.toByteArray(Charsets.UTF_8)))
        }.getOrNull() ?: return LyricDocument.EMPTY

        val paragraphs = document.getElementsByTagNameNS(NS_TTML, "p")
            .let { nodes -> List(nodes.length) { nodes.item(it) } }
            .filterIsInstance<Element>()
            .ifEmpty {
                // 部分生成器不给 tt 命名空间，退化为按标签名查找。
                document.getElementsByTagName("p").let { nodes ->
                    List(nodes.length) { nodes.item(it) }.filterIsInstance<Element>()
                }
            }

        val lines = mutableListOf<LyricLine>()
        for (paragraph in paragraphs) {
            val lineStart = paragraph.timeAttr("begin")
            val lineEnd = paragraph.timeAttr("end") ?: lineStart
            if (lineStart == null) {
                // 有翻译/音译但没有时间轴的段落只可能是元数据，跳过。
                continue
            }

            val mainWords = mutableListOf<LyricWord>()
            var translated = ""
            var roman = ""
            val backgroundWords = mutableListOf<LyricWord>()

            paragraph.childNodes.forEachChild { child ->
                if (child !is Element) {
                    // <p> 里可能有裸文本节点与 span 交错（部分生成器会这样写）。
                    //
                    // 关键：英文/罗马音歌词的单词间空格本身就写成 `<span>Re</span> <span>So</span>`
                    // 这种纯空白文本节点，直接 trim 掉空格会把 "Re So" 粘成 "ReSo"。
                    // 因此只压缩「含换行的缩进空白」，纯空格保留为单空格。
                    val raw = child.textContent.orEmpty()
                    if (raw.isEmpty()) return@forEachChild
                    val normalized = if (raw.any { it == '\n' || it == '\r' || it == '\u3000' }) {
                        // 换行/全角空格只可能是排版缩进，不是歌词内容。
                        raw.filterNot { it == '\n' || it == '\r' || it == '\u3000' }.trim()
                    } else {
                        // 保持原样（含单词间空格）。
                        raw
                    }
                    if (normalized.isNotEmpty()) {
                        mainWords += LyricWord(lineStart, lineEnd ?: lineStart, normalized)
                    }
                    return@forEachChild
                }
                val role = child.ttmAttr("role")
                when (role) {
                    ROLE_TRANSLATION -> translated = child.textContent.orEmpty().trim()
                    ROLE_ROMAN -> roman = child.textContent.orEmpty().trim()
                    ROLE_BG -> collectWords(child, backgroundWords)
                    else -> collectWords(child, mainWords)
                }
            }

            // 文本节点与 span 混排时容易产生连续空格，最后统一收一下，
            // 但不对中文行做 trim —— 中文歌词本来就不靠空格分词。
            val normalizedWords = mergeSpaceOnlyWords(normalizeWordSpacing(mainWords))

            val agent = paragraph.ttmAttr("agent")
            if (normalizedWords.isEmpty()) {
                val text = paragraph.textContent.orEmpty().trim()
                if (text.isNotEmpty()) {
                    normalizedWords += LyricWord(lineStart, lineEnd ?: lineStart, text)
                }
            }
            if (normalizedWords.isEmpty()) continue

            lines += LyricLine(
                startMs = normalizedWords.minOf { it.startMs },
                endMs = maxOf(normalizedWords.maxOf { it.endMs }, lineEnd ?: 0L),
                words = normalizedWords.sortedBy { it.startMs },
                translated = translated,
                roman = roman,
                isBackground = false,
                isDuet = !agent.isNullOrBlank() && agent != "v1",
            )
            if (backgroundWords.isNotEmpty()) {
                lines += LyricLine(
                    startMs = backgroundWords.minOf { it.startMs },
                    endMs = backgroundWords.maxOf { it.endMs },
                    words = backgroundWords.sortedBy { it.startMs },
                    isBackground = true,
                )
            }
        }

        val sorted = lines.sortedBy { it.startMs }
        return if (sorted.isEmpty()) {
            LyricDocument.EMPTY
        } else {
            LyricDocument(sorted, LyricSource.TTML)
        }
    }

    /** span 可能嵌套（背景和声里再套 words），递归收集带 begin 的叶子节点。 */
    private fun collectWords(element: Element, into: MutableList<LyricWord>) {
        val start = element.timeAttr("begin")
        val end = element.timeAttr("end")
        val hasChildSpans = element.hasSpanChild()
        if (start != null && !hasChildSpans) {
            val text = element.textContent.orEmpty()
            if (text.isNotBlank()) {
                into += LyricWord(start, end ?: start, text)
            }
            return
        }
        val before = into.size
        element.childNodes.forEachChild { child ->
            if (child is Element) collectWords(child, into)
        }
        // 自身有文字、但子节点没产出任何词（少见）：按整段补上。
        if (start != null && into.size == before) {
            val text = element.textContent.orEmpty().trim()
            if (text.isNotEmpty()) into += LyricWord(start, end ?: start, text)
        }
    }

    /**
     * 把连续空格压缩成一个。
     *
     * AMLL 的英文/罗马音歌词用「纯空格文本节点」分隔单词，
     * 而缩进换行被上面过滤掉后可能留下多个连续空格；
     * 保留一个空格既能让 `Re So So` 正确分词，也不会出现双空格。
     */
    /**
     * 纯空格文本节点的清理。
     *
     * 空格只起分词作用，没有自己的演唱时长，所以这里把它的时间也标成「零宽」，
     * 交给 [mergeSpaceOnlyWords] 并入前一个词时**不延长前词**，
     * 否则 `Re` 会一直亮到整行结束、后面的字永远到不了完全高亮。
     */
    private fun normalizeWordSpacing(words: List<LyricWord>): MutableList<LyricWord> {
        val result = mutableListOf<LyricWord>()
        for (word in words) {
            if (word.text.all { it == ' ' }) {
                if (result.isNotEmpty() && !result.last().text.all { it == ' ' }) {
                    // 零宽：start == end，表示「只在视觉上补一个空格」。
                    result += word.copy(startMs = word.startMs, endMs = word.startMs, text = " ")
                }
            } else {
                result += word
            }
        }
        if (result.isNotEmpty() && result.first().text.all { it == ' ' }) result.removeAt(0)
        if (result.isNotEmpty() && result.last().text.all { it == ' ' }) result.removeAt(result.lastIndex)
        return result
    }

    /**
     * 单空格词与相邻词合并：空格追加到前一个词的文本末尾，
     * 但**不改变前一个词的结束时间**——空格不需要演唱。
     */
    private fun mergeSpaceOnlyWords(words: List<LyricWord>): MutableList<LyricWord> {
        val result = mutableListOf<LyricWord>()
        for (word in words) {
            if (word.text == " " && result.isNotEmpty()) {
                val previous = result[result.lastIndex]
                result[result.lastIndex] = previous.copy(text = previous.text + " ")
            } else {
                result += word
            }
        }
        return result
    }

    private fun Element.hasSpanChild(): Boolean {
        var found = false
        childNodes.forEachChild { child ->
            if (child is Element && (child.localName == "span" || child.tagName == "span")) found = true
        }
        return found
    }

    private inline fun org.w3c.dom.NodeList.forEachChild(action: (Node) -> Unit) {
        for (index in 0 until length) {
            val node = item(index) ?: continue
            action(node)
        }
    }

    private fun Element.timeAttr(name: String): Long? {
        val raw = getAttribute(name).takeIf { it.isNotBlank() }
            ?: getAttributeNS(NS_TTML, name).takeIf { it.isNotBlank() }
            ?: return null
        return parseTimestamp(raw)
    }

    private fun Element.ttmAttr(name: String): String? {
        val namespaced = getAttributeNS(NS_TTM, name)
        if (!namespaced.isNullOrBlank()) return namespaced
        val prefixed = getAttribute("ttm:$name")
        if (prefixed.isNotBlank()) return prefixed
        return getAttribute(name).takeIf { it.isNotBlank() }
    }

    /** 支持 "00:29.231" / "00:29.231" / "1:02:03.500" / "29.231" 等写法。 */
    internal fun parseTimestamp(raw: String): Long? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        val parts = value.split(':')
        return runCatching {
            when (parts.size) {
                3 -> {
                    val h = parts[0].toDouble()
                    val m = parts[1].toDouble()
                    val s = parts[2].toDouble()
                    ((h * 3600 + m * 60 + s) * 1000).toLong()
                }
                2 -> {
                    val m = parts[0].toDouble()
                    val s = parts[1].toDouble()
                    ((m * 60 + s) * 1000).toLong()
                }
                else -> (value.toDouble() * 1000).toLong()
            }
        }.getOrNull()
    }
}
