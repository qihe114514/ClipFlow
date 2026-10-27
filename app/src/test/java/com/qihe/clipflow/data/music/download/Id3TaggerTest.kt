package com.qihe.clipflow.data.music.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Id3TaggerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /** 最小 MP3 头：ID3v1 的空帧 + 几个 MPEG 帧同步字节，足以让标签逻辑工作。 */
    private fun fakeMp3(): File {
        val file = tempFolder.newFile("song.mp3")
        file.writeBytes(ByteArray(256) { 0x11 })
        return file
    }

    @Test
    fun writesId3v2HeaderWithTitleAndArtist() {
        val file = fakeMp3()
        val ok = Id3Tagger.write(
            file,
            Id3Tagger.Tag(title = "晴天", artist = "周杰伦", album = "叶惠美"),
        )

        assertTrue(ok)
        val bytes = file.readBytes()
        assertEquals('I'.code.toByte(), bytes[0])
        assertEquals('D'.code.toByte(), bytes[1])
        assertEquals('3'.code.toByte(), bytes[2])
        assertEquals(0x03.toByte(), bytes[3])
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.contains("TIT2"))
        assertTrue(text.contains("TPE1"))
        assertTrue(text.contains("TALB"))
    }

    @Test
    fun lyricFrameAndCoverFrameAreWritten() {
        val file = fakeMp3()
        Id3Tagger.write(
            file,
            Id3Tagger.Tag(
                title = "t",
                lyric = "[00:01.00]第一句",
                coverBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()),
            ),
        )

        val text = String(file.readBytes(), Charsets.ISO_8859_1)
        assertTrue(text.contains("USLT"))
        assertTrue(text.contains("APIC"))
        assertTrue(text.contains("image/jpeg") || text.contains("image/png"))
    }

    @Test
    fun existingTagIsReplacedRatherThanStacked() {
        val file = fakeMp3()
        Id3Tagger.write(file, Id3Tagger.Tag(title = "第一次"))
        val firstSize = Id3Tagger.existingTagSize(file)
        Id3Tagger.write(file, Id3Tagger.Tag(title = "第二次"))

        val bytes = file.readBytes()
        // 只有一个 ID3 头，且第二次的标题覆盖第一次。
        assertEquals(1, countId3Headers(bytes))
        val text = String(bytes, Charsets.ISO_8859_1)
        assertTrue(text.contains("TIT2"))
        assertTrue(firstSize > 0)
    }

    @Test
    fun originalAudioBytesArePreserved() {
        val file = tempFolder.newFile("audio.mp3")
        val payload = ByteArray(128) { (it % 200).toByte() }
        file.writeBytes(payload)
        Id3Tagger.write(file, Id3Tagger.Tag(title = "x"))

        val bytes = file.readBytes()
        val audioStart = Id3Tagger.existingTagSize(file).toInt()
        assertTrue(audioStart > 0)
        assertEquals(payload.toList(), bytes.copyOfRange(audioStart, bytes.size).toList())
    }

    @Test
    fun nonMp3FileIsSkipped() {
        val file = tempFolder.newFile("song.m4a")
        file.writeBytes(ByteArray(64))
        val ok = Id3Tagger.write(file, Id3Tagger.Tag(title = "x"))

        assertEquals(false, ok)
        assertEquals(64L, file.length())
    }

    @Test
    fun emptyFileIsSkipped() {
        val file = tempFolder.newFile("empty.mp3")
        assertEquals(false, Id3Tagger.write(file, Id3Tagger.Tag(title = "x")))
    }

    @Test
    fun headerSizeIsSyncSafe() {
        val file = fakeMp3()
        Id3Tagger.write(file, Id3Tagger.Tag(title = "标题", artist = "歌手", lyric = "歌词"))
        val bytes = file.readBytes()
        // 所有长度字节必须是 7bit，避免被误认为帧同步。
        for (index in 6..9) {
            assertTrue((bytes[index].toInt() and 0x80) == 0)
        }
    }

    @Test
    fun imageMimeIsDetectedFromMagicBytes() {
        // 网易云封面 URL 带 .jpg，但实际常返回 PNG；MIME 写错会导致封面不显示。
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0)
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0)
        val gif = byteArrayOf('G'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), '8'.code.toByte(), 0)

        assertEquals("image/png", Id3Tagger.detectImageMime(png))
        assertEquals("image/jpeg", Id3Tagger.detectImageMime(jpeg))
        assertEquals("image/gif", Id3Tagger.detectImageMime(gif))
        assertEquals("image/jpeg", Id3Tagger.detectImageMime(byteArrayOf()))
    }

    @Test
    fun pngCoverWritesPngMimeIntoApicFrame() {
        val file = fakeMp3()
        val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 1, 2, 3)
        Id3Tagger.write(file, Id3Tagger.Tag(title = "t", coverBytes = png))

        val text = String(file.readBytes(), Charsets.ISO_8859_1)
        assertTrue(text.contains("APIC"))
        assertTrue(text.contains("image/png"))
    }

    private fun countId3Headers(bytes: ByteArray): Int {
        var count = 0
        var offset = 0
        while (offset + 10 <= bytes.size) {
            if (bytes[offset] == 'I'.code.toByte() &&
                bytes[offset + 1] == 'D'.code.toByte() &&
                bytes[offset + 2] == '3'.code.toByte()
            ) {
                count++
                val size = ((bytes[offset + 6].toInt() and 0x7F) shl 21) or
                    ((bytes[offset + 7].toInt() and 0x7F) shl 14) or
                    ((bytes[offset + 8].toInt() and 0x7F) shl 7) or
                    (bytes[offset + 9].toInt() and 0x7F)
                offset += 10 + size
            } else {
                offset++
            }
        }
        return count
    }
}
