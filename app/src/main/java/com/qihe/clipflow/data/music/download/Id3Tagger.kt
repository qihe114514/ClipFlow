package com.qihe.clipflow.data.music.download

import java.io.File
import java.io.RandomAccessFile

/**
 * 给 MP3 写入 ID3v2.3 标签（标题 / 艺术家 / 专辑 / 封面 / 歌词）。
 *
 * 为什么手写而不是引第三方库：本项目只需要「下载后一次性打标签」，
 * ID3v2.3 的帧结构简单稳定，手写不到 200 行就能避免额外依赖，
 * 也能精确控制 APIC（封面）与 USLT（歌词）两个关键帧。
 *
 * 参考：ID3v2.3 规范 https://id3.org/id3v2.3.0
 */
object Id3Tagger {

    data class Tag(
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val lyric: String = "",
        val coverBytes: ByteArray? = null,
    )

    /**
     * 直接把标签写进 MP3 文件头。已有 ID3v2 标签时先移除，避免叠加。
     * 非 MP3（如 m4a）跳过，返回 false。
     */
    fun write(file: File, tag: Tag): Boolean {
        if (!file.exists() || file.length() == 0L) return false
        if (!file.name.endsWith(".mp3", ignoreCase = true)) return false

        return runCatching {
            val frames = buildList {
                tag.title.takeIf { it.isNotBlank() }?.let { add(frame("TIT2", it.toBytesUtf16WithBom())) }
                tag.artist.takeIf { it.isNotBlank() }?.let { add(frame("TPE1", it.toBytesUtf16WithBom())) }
                tag.album.takeIf { it.isNotBlank() }?.let { add(frame("TALB", it.toBytesUtf16WithBom())) }
                tag.lyric.takeIf { it.isNotBlank() }?.let {
                    // USLT: 编码(0x01=UTF-16) + 语言(3) + 内容描述(双字节 0 结束) + 歌词
                    val payload = byteArrayOf(0x01) +
                        "chi".toByteArray(Charsets.ISO_8859_1) +
                        byteArrayOf(0x00, 0x00) +
                        byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
                        it.toBytesUtf16()
                    add(frame("USLT", payload))
                }
                tag.coverBytes?.takeIf { it.isNotEmpty() }?.let { bytes ->
                    // APIC: 编码(0x00=ISO-8859-1) + MIME\0 + 图片类型(3=封面) + 描述\0 + 图片数据
                    val mime = detectImageMime(bytes)
                    val payload = byteArrayOf(0x00) +
                        mime.toByteArray(Charsets.ISO_8859_1) +
                        byteArrayOf(0x00) +
                        byteArrayOf(0x03) +
                        byteArrayOf(0x00) +
                        bytes
                    add(frame("APIC", payload))
                }
            }
            if (frames.isEmpty()) return@runCatching false

            val body = frames.reduce { acc, bytes -> acc + bytes }
            val header = buildId3Header(body.size)

            // 读出原有音频数据（跳过旧 ID3v2 标签）。
            val audioStart = existingTagSize(file)
            val audio = ByteArray((file.length() - audioStart).toInt().coerceAtLeast(0))
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(audioStart)
                raf.readFully(audio)
            }

            file.outputStream().use { out ->
                out.write(header)
                out.write(body)
                out.write(audio)
            }
            true
        }.getOrDefault(false)
    }

    /** ID3v2.3 头：'ID3' + 版本(3,0) + flags(0) + 同步安全整数长度。 */
    private fun buildId3Header(bodySize: Int): ByteArray {
        val size = bodySize
        return byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            0x03, 0x00, 0x00,
            ((size shr 21) and 0x7F).toByte(),
            ((size shr 14) and 0x7F).toByte(),
            ((size shr 7) and 0x7F).toByte(),
            (size and 0x7F).toByte(),
        )
    }

    /** 帧头：4 字节 ID + 4 字节大小 + 2 字节 flags。 */
    private fun frame(id: String, payload: ByteArray): ByteArray {
        val size = payload.size
        return id.toByteArray(Charsets.ISO_8859_1) +
            byteArrayOf(
                ((size shr 24) and 0xFF).toByte(),
                ((size shr 16) and 0xFF).toByte(),
                ((size shr 8) and 0xFF).toByte(),
                (size and 0xFF).toByte(),
                0x00, 0x00,
            ) +
            payload
    }

    /**
     * 根据魔数推断封面 MIME。
     *
     * 网易云的封面 URL 一律带 `.jpg`，但实际返回 PNG 的情况很常见；
     * APIC 帧的 MIME 与实际字节不符时，部分播放器（含系统音乐）会直接不显示封面。
     */
    internal fun detectImageMime(bytes: ByteArray): String = when {
        bytes.size < 4 -> "image/jpeg"
        bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte() -> "image/png"
        bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() -> "image/gif"
        bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() -> "image/webp"
        else -> "image/jpeg"
    }

    /** 已有 ID3v2 标签总长度（含头），无标签返回 0。 */
    internal fun existingTagSize(file: File): Long {
        if (file.length() < 10) return 0L
        val header = ByteArray(10)
        RandomAccessFile(file, "r").use { raf -> raf.readFully(header) }
        if (header[0] != 'I'.code.toByte() ||
            header[1] != 'D'.code.toByte() ||
            header[2] != '3'.code.toByte()
        ) {
            return 0L
        }
        val size = ((header[6].toInt() and 0x7F) shl 21) or
            ((header[7].toInt() and 0x7F) shl 14) or
            ((header[8].toInt() and 0x7F) shl 7) or
            (header[9].toInt() and 0x7F)
        val footer = if (header[5].toInt() and 0x10 != 0) 10 else 0
        return 10L + size + footer
    }

    /** 编码字节 0x01 = UTF-16（带 BOM），正文用 little-endian 编码。 */
    private fun String.toBytesUtf16WithBom(): ByteArray =
        byteArrayOf(0x01) + byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + toBytesUtf16()

    private fun String.toBytesUtf16(): ByteArray =
        toByteArray(Charsets.UTF_16LE)
}
