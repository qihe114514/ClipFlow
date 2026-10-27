package com.qihe.clipflow.data.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QRC 解密回归测试。
 *
 * 期望值由参照实现（QrcKit，MIT）离线生成：
 * 明文 → zlib → 魔改 3DES(ECB) → 十六进制。
 * 只要位运算有一处错位，解出来就不是合法 zlib 流，这些用例会立刻失败。
 */
class QrcCipherTest {

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }

    private fun decryptHex(hex: String): String? =
        QrcCipher.decryptBytes(hexToBytes(hex))?.toString(Charsets.UTF_8)

    @Test
    fun `decrypts simple word level line`() {
        val hex = "3cb087ae1996444283e3075e09d5648a8d96f2bb3ccbef438ae18752964bd0bc00c5cb17d34ad380"
        assertEquals("[0,2250]晴(0,160)天(160,160)", decryptHex(hex))
    }

    @Test
    fun `decrypts multi word line with spaces`() {
        val hex = "117072654d8944a0ba311261fdb6150621c489dc03f426313166a232d4bdb597" +
            "7a4eeb5059f34ef782e46fe94dc86fb41794e746c469d0d788e1ad1c2123bdbd"
        assertEquals(
            "[190871,1984]For (190871,361)the (191232,172)first (191404,376)time",
            decryptHex(hex),
        )
    }

    @Test
    fun `decrypts cjk punctuation line`() {
        val hex = "bb1db48dc814ca52cf6a42b8bfb14d523b28f81f99ffe39a9c5e18aa789e14a3"
        assertEquals("[0,1000]「()」<test>", decryptHex(hex))
    }

    @Test
    fun `rejects payload that is not valid cipher text`() {
        // 全零字节解出来不是 zlib 流，必须返回 null 而不是抛异常。
        assertNull(QrcCipher.decryptBytes(ByteArray(16)))
    }

    @Test
    fun `rejects empty payload`() {
        assertNull(QrcCipher.decrypt(""))
        assertNull(QrcCipher.decryptBytes(ByteArray(0)))
    }

    @Test
    fun `decrypt returns null for garbage hex`() {
        assertNull(QrcCipher.decrypt("00112233445566778899aabbccddeeff"))
    }

    @Test
    fun `payload decoder accepts hex and base64`() {
        val raw = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val hex = raw.joinToString("") { "%02x".format(it) }
        assertTrue(QrcCipher.decodePayload(hex)!!.contentEquals(raw))
        val base64 = java.util.Base64.getEncoder().encodeToString(raw)
        assertTrue(QrcCipher.decodePayload(base64)!!.contentEquals(raw))
    }
}
