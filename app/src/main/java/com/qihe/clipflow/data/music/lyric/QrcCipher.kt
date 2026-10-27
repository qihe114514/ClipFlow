package com.qihe.clipflow.data.music.lyric

/**
 * QQ 音乐 QRC 歌词解密。
 *
 * QQ 音乐下发的逐字歌词是「XML 明文 → zlib 压缩 → 类 DES 加密 → 十六进制字符串」。
 * 这里的算法移植自 QrcKit（MIT，https://github.com/T1m3Prt/QrcKit）的
 * 魔改 Triple-DES：与标准 3DES 的差别在于位序约定，因此不能直接用
 * JCE 的 `DESede`，必须按同样的位运算重算。
 *
 * 只用于读取官方歌词做展示，不涉及音频解密。
 */
object QrcCipher {

    private val K1 = "!@#)(NHLiuy*$%^&".toByteArray(Charsets.US_ASCII)
    private val K2 = "123ZXC!@#)(*$%^&".toByteArray(Charsets.US_ASCII)
    private val K3 = "!@#)(*$%^&abcDEF".toByteArray(Charsets.US_ASCII)

    // 解密顺序：D(K1) → E(K2) → D(K3)
    private val decryptSchedules by lazy {
        listOf(keySchedule(K1, true), keySchedule(K2, false), keySchedule(K3, true))
    }

    private val SBOX = arrayOf(
        intArrayOf(14, 4, 13, 1, 2, 15, 11, 8, 3, 10, 6, 12, 5, 9, 0, 7, 0, 15, 7, 4, 14, 2, 13, 1, 10, 6, 12, 11, 9, 5, 3, 8, 4, 1, 14, 8, 13, 6, 2, 11, 15, 12, 9, 7, 3, 10, 5, 0, 15, 12, 8, 2, 4, 9, 1, 7, 5, 11, 3, 14, 10, 0, 6, 13),
        intArrayOf(15, 1, 8, 14, 6, 11, 3, 4, 9, 7, 2, 13, 12, 0, 5, 10, 3, 13, 4, 7, 15, 2, 8, 15, 12, 0, 1, 10, 6, 9, 11, 5, 0, 14, 7, 11, 10, 4, 13, 1, 5, 8, 12, 6, 9, 3, 2, 15, 13, 8, 10, 1, 3, 15, 4, 2, 11, 6, 7, 12, 0, 5, 14, 9),
        intArrayOf(10, 0, 9, 14, 6, 3, 15, 5, 1, 13, 12, 7, 11, 4, 2, 8, 13, 7, 0, 9, 3, 4, 6, 10, 2, 8, 5, 14, 12, 11, 15, 1, 13, 6, 4, 9, 8, 15, 3, 0, 11, 1, 2, 12, 5, 10, 14, 7, 1, 10, 13, 0, 6, 9, 8, 7, 4, 15, 14, 3, 11, 5, 2, 12),
        intArrayOf(7, 13, 14, 3, 0, 6, 9, 10, 1, 2, 8, 5, 11, 12, 4, 15, 13, 8, 11, 5, 6, 15, 0, 3, 4, 7, 2, 12, 1, 10, 14, 9, 10, 6, 9, 0, 12, 11, 7, 13, 15, 1, 3, 14, 5, 2, 8, 4, 3, 15, 0, 6, 10, 10, 13, 8, 9, 4, 5, 11, 12, 7, 2, 14),
        intArrayOf(2, 12, 4, 1, 7, 10, 11, 6, 8, 5, 3, 15, 13, 0, 14, 9, 14, 11, 2, 12, 4, 7, 13, 1, 5, 0, 15, 10, 3, 9, 8, 6, 4, 2, 1, 11, 10, 13, 7, 8, 15, 9, 12, 5, 6, 3, 0, 14, 11, 8, 12, 7, 1, 14, 2, 13, 6, 15, 0, 9, 10, 4, 5, 3),
        intArrayOf(12, 1, 10, 15, 9, 2, 6, 8, 0, 13, 3, 4, 14, 7, 5, 11, 10, 15, 4, 2, 7, 12, 9, 5, 6, 1, 13, 14, 0, 11, 3, 8, 9, 14, 15, 5, 2, 8, 12, 3, 7, 0, 4, 10, 1, 13, 11, 6, 4, 3, 2, 12, 9, 5, 15, 10, 11, 14, 1, 7, 6, 0, 8, 13),
        intArrayOf(4, 11, 2, 14, 15, 0, 8, 13, 3, 12, 9, 7, 5, 10, 6, 1, 13, 0, 11, 7, 4, 9, 1, 10, 14, 3, 5, 12, 2, 15, 8, 6, 1, 4, 11, 13, 12, 3, 7, 14, 10, 15, 6, 8, 0, 5, 9, 2, 6, 11, 13, 8, 1, 4, 10, 7, 9, 5, 0, 15, 14, 2, 3, 12),
        intArrayOf(13, 2, 8, 4, 6, 15, 11, 1, 10, 9, 3, 14, 5, 0, 12, 7, 1, 15, 13, 8, 10, 3, 7, 4, 12, 5, 6, 11, 0, 14, 9, 2, 7, 11, 4, 1, 9, 12, 14, 2, 0, 6, 10, 13, 15, 3, 5, 8, 2, 1, 14, 7, 4, 10, 8, 13, 15, 12, 9, 0, 3, 5, 6, 11),
    )

    private val SHIFT = intArrayOf(1, 1, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2, 2, 2, 2, 1)
    private val PC_C = intArrayOf(56, 48, 40, 32, 24, 16, 8, 0, 57, 49, 41, 33, 25, 17, 9, 1, 58, 50, 42, 34, 26, 18, 10, 2, 59, 51, 43, 35)
    private val PC_D = intArrayOf(62, 54, 46, 38, 30, 22, 14, 6, 61, 53, 45, 37, 29, 21, 13, 5, 60, 52, 44, 36, 28, 20, 12, 4, 27, 19, 11, 3)
    private val PC2 = intArrayOf(13, 16, 10, 23, 0, 4, 2, 27, 14, 5, 20, 9, 22, 18, 11, 3, 25, 7, 15, 6, 26, 19, 12, 1, 40, 51, 30, 36, 46, 54, 29, 39, 50, 44, 32, 47, 43, 48, 38, 55, 33, 52, 45, 41, 49, 35, 28, 31)
    private val P_BITS = intArrayOf(15, 6, 19, 20, 28, 11, 27, 16, 0, 14, 22, 25, 4, 17, 30, 9, 1, 7, 23, 13, 31, 26, 2, 8, 18, 12, 29, 5, 21, 10, 3, 24)

    private val IP_S0 = intArrayOf(57, 49, 41, 33, 25, 17, 9, 1, 59, 51, 43, 35, 27, 19, 11, 3, 61, 53, 45, 37, 29, 21, 13, 5, 63, 55, 47, 39, 31, 23, 15, 7)
    private val IP_S1 = intArrayOf(56, 48, 40, 32, 24, 16, 8, 0, 58, 50, 42, 34, 26, 18, 10, 2, 60, 52, 44, 36, 28, 20, 12, 4, 62, 54, 46, 38, 30, 22, 14, 6)

    /**
     * 把 QQ 音乐下发的歌词载荷解成 XML 明文。
     *
     * @param payload 接口返回的十六进制串（部分实现直接给 base64 后的二进制，见 [decodePayload]）。
     * @return 解密后的 XML；无法识别时返回 null。
     */
    fun decrypt(payload: String): String? = runCatching {
        val bytes = decodePayload(payload) ?: return null
        val plain = decryptBytes(bytes) ?: return null
        String(plain, Charsets.UTF_8)
    }.getOrNull()

    /** 载荷可能是十六进制串，也可能是 base64 编码的原始密文。 */
    internal fun decodePayload(payload: String): ByteArray? {
        val trimmed = payload.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.length % 2 == 0 && trimmed.all { it.isHexDigit() }) {
            return hexToBytes(trimmed)
        }
        return runCatching { java.util.Base64.getDecoder().decode(trimmed) }.getOrNull()
    }

    internal fun decryptBytes(cipherText: ByteArray): ByteArray? {
        val usable = cipherText.size - cipherText.size % 8
        if (usable <= 0) return null
        val out = ByteArray(usable)
        val block = ByteArray(8)
        var offset = 0
        while (offset < usable) {
            System.arraycopy(cipherText, offset, block, 0, 8)
            var current = block
            for (schedule in decryptSchedules) current = cryptBlock(current, schedule)
            System.arraycopy(current, 0, out, offset, 8)
            offset += 8
        }
        return inflate(out)
    }

    /**
     * 解压。
     *
     * 输出缓冲区必须按实际长度扩容：歌词的压缩比可以到 5~10 倍，
     * 固定大小缓冲区会把长歌词静默截断成半份。
     */
    private fun inflate(data: ByteArray): ByteArray? = runCatching {
        val inflater = java.util.zip.Inflater()
        try {
            inflater.setInput(data)
            val output = java.io.ByteArrayOutputStream(data.size * 4 + 256)
            val buffer = ByteArray(8 * 1024)
            var idleRounds = 0
            while (!inflater.finished()) {
                val length = inflater.inflate(buffer)
                if (length == 0) {
                    // 输入耗尽或需要字典说明数据不完整；连续空转也直接放弃，
                    // 否则遇到畸形数据会在这里无限循环。
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                    if (++idleRounds >= 3) break
                    continue
                }
                idleRounds = 0
                output.write(buffer, 0, length)
            }
            val bytes = output.toByteArray()
            if (bytes.isEmpty()) null else bytes
        } finally {
            inflater.end()
        }
    }.getOrNull()

    private fun Char.isHexDigit(): Boolean =
        this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private fun hexToBytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { index ->
            hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }

    // ==================== DES 位运算 ====================

    private fun bitFromBytes(source: ByteArray, bit: Int, target: Int): Int {
        val byteIndex = bit / 32 * 4 + 3 - (bit % 32) / 8
        val value = (source[byteIndex].toInt() shr (7 - bit % 8)) and 1
        return value shl target
    }

    private fun bitRight(value: Int, bit: Int, target: Int): Int =
        ((value shr (31 - bit)) and 1) shl target

    /**
     * 取 `value` 的第 `bit` 位（0 = 最高位），放到结果的第 `target` 位。
     *
     * 这里必须用 `ushr`：掩码 `0x80000000` 在 Kotlin 里是负数，
     * 算术右移会把符号位带下来，结果与参照实现（无符号语义）不一致。
     */
    private fun bitLeft(value: Int, bit: Int, target: Int): Int =
        ((value shl bit) and 0x80000000.toInt()) ushr target

    private fun sboxIndex(value: Int): Int =
        (value and 0x20) or ((value and 0x1f) shr 1) or ((value and 1) shl 4)

    private fun initialPermutation(input: ByteArray): IntArray {
        var s0 = 0
        var s1 = 0
        for (i in IP_S0.indices) {
            s0 = s0 or bitFromBytes(input, IP_S0[i], 31 - i)
            s1 = s1 or bitFromBytes(input, IP_S1[i], 31 - i)
        }
        return intArrayOf(s0, s1)
    }

    private fun inverseInitialPermutation(s0: Int, s1: Int): ByteArray {
        val out = ByteArray(8)
        out[3] = (bitRight(s1, 7, 7) or bitRight(s0, 7, 6) or bitRight(s1, 15, 5) or bitRight(s0, 15, 4) or
            bitRight(s1, 23, 3) or bitRight(s0, 23, 2) or bitRight(s1, 31, 1) or bitRight(s0, 31, 0)).toByte()
        out[2] = (bitRight(s1, 6, 7) or bitRight(s0, 6, 6) or bitRight(s1, 14, 5) or bitRight(s0, 14, 4) or
            bitRight(s1, 22, 3) or bitRight(s0, 22, 2) or bitRight(s1, 30, 1) or bitRight(s0, 30, 0)).toByte()
        out[1] = (bitRight(s1, 5, 7) or bitRight(s0, 5, 6) or bitRight(s1, 13, 5) or bitRight(s0, 13, 4) or
            bitRight(s1, 21, 3) or bitRight(s0, 21, 2) or bitRight(s1, 29, 1) or bitRight(s0, 29, 0)).toByte()
        out[0] = (bitRight(s1, 4, 7) or bitRight(s0, 4, 6) or bitRight(s1, 12, 5) or bitRight(s0, 12, 4) or
            bitRight(s1, 20, 3) or bitRight(s0, 20, 2) or bitRight(s1, 28, 1) or bitRight(s0, 28, 0)).toByte()
        out[7] = (bitRight(s1, 3, 7) or bitRight(s0, 3, 6) or bitRight(s1, 11, 5) or bitRight(s0, 11, 4) or
            bitRight(s1, 19, 3) or bitRight(s0, 19, 2) or bitRight(s1, 27, 1) or bitRight(s0, 27, 0)).toByte()
        out[6] = (bitRight(s1, 2, 7) or bitRight(s0, 2, 6) or bitRight(s1, 10, 5) or bitRight(s0, 10, 4) or
            bitRight(s1, 18, 3) or bitRight(s0, 18, 2) or bitRight(s1, 26, 1) or bitRight(s0, 26, 0)).toByte()
        out[5] = (bitRight(s1, 1, 7) or bitRight(s0, 1, 6) or bitRight(s1, 9, 5) or bitRight(s0, 9, 4) or
            bitRight(s1, 17, 3) or bitRight(s0, 17, 2) or bitRight(s1, 25, 1) or bitRight(s0, 25, 0)).toByte()
        out[4] = (bitRight(s1, 0, 7) or bitRight(s0, 0, 6) or bitRight(s1, 8, 5) or bitRight(s0, 8, 4) or
            bitRight(s1, 16, 3) or bitRight(s0, 16, 2) or bitRight(s1, 24, 1) or bitRight(s0, 24, 0)).toByte()
        return out
    }

    private fun feistel(state: Int, key: IntArray): Int {
        val t1 = bitLeft(state, 31, 0) or ((state and 0xf0000000.toInt()) ushr 1) or
            bitLeft(state, 4, 5) or bitLeft(state, 3, 6) or ((state and 0x0f000000) shr 3) or
            bitLeft(state, 8, 11) or bitLeft(state, 7, 12) or ((state and 0x00f00000) shr 5) or
            bitLeft(state, 12, 17) or bitLeft(state, 11, 18) or ((state and 0x000f0000) shr 7) or
            bitLeft(state, 16, 23)
        val t2 = bitLeft(state, 15, 0) or ((state and 0x0000f000) shl 15) or
            bitLeft(state, 20, 5) or bitLeft(state, 19, 6) or ((state and 0x00000f00) shl 13) or
            bitLeft(state, 24, 11) or bitLeft(state, 23, 12) or ((state and 0x000000f0) shl 11) or
            bitLeft(state, 28, 17) or bitLeft(state, 27, 18) or ((state and 0x0000000f) shl 9) or
            bitLeft(state, 0, 23)
        val lr = intArrayOf(
            (t1 shr 24) and 255,
            (t1 shr 16) and 255,
            (t1 shr 8) and 255,
            (t2 shr 24) and 255,
            (t2 shr 16) and 255,
            (t2 shr 8) and 255,
        )
        for (i in 0 until 6) lr[i] = lr[i] xor key[i]

        val s = (SBOX[0][sboxIndex(lr[0] shr 2)] shl 28) or
            (SBOX[1][sboxIndex(((lr[0] and 3) shl 4) or (lr[1] shr 4))] shl 24) or
            (SBOX[2][sboxIndex(((lr[1] and 15) shl 2) or (lr[2] shr 6))] shl 20) or
            (SBOX[3][sboxIndex(lr[2] and 63)] shl 16) or
            (SBOX[4][sboxIndex(lr[3] shr 2)] shl 12) or
            (SBOX[5][sboxIndex(((lr[3] and 3) shl 4) or (lr[4] shr 4))] shl 8) or
            (SBOX[6][sboxIndex(((lr[4] and 15) shl 2) or (lr[5] shr 6))] shl 4) or
            SBOX[7][sboxIndex(lr[5] and 63)]

        var out = 0
        for (i in P_BITS.indices) {
            out = out or bitLeft(s, P_BITS[i], i)
        }
        return out
    }

    private fun keySchedule(key: ByteArray, decrypt: Boolean): Array<IntArray> {
        var c = 0
        var d = 0
        for (i in 0 until 28) {
            c = c or bitFromBytes(key, PC_C[i], 31 - i)
            d = d or bitFromBytes(key, PC_D[i], 31 - i)
        }
        val schedule = Array(16) { IntArray(6) }
        for (i in 0 until 16) {
            c = ((c shl SHIFT[i]) or (c ushr (28 - SHIFT[i]))) and 0xfffffff0.toInt()
            d = ((d shl SHIFT[i]) or (d ushr (28 - SHIFT[i]))) and 0xfffffff0.toInt()
            val target = if (decrypt) 15 - i else i
            for (j in 0 until 24) {
                schedule[target][j / 8] = schedule[target][j / 8] or bitRight(c, PC2[j], 7 - (j % 8))
            }
            for (j in 24 until 48) {
                schedule[target][j / 8] = schedule[target][j / 8] or bitRight(d, PC2[j] - 27, 7 - (j % 8))
            }
        }
        return schedule
    }

    private fun cryptBlock(input: ByteArray, schedule: Array<IntArray>): ByteArray {
        val permuted = initialPermutation(input)
        var s0 = permuted[0]
        var s1 = permuted[1]
        for (index in 0 until 15) {
            val temp = s1
            s1 = feistel(s1, schedule[index]) xor s0
            s0 = temp
        }
        s0 = feistel(s1, schedule[15]) xor s0
        return inverseInitialPermutation(s0, s1)
    }
}
