package com.qihe.clipflow.data.preferences

data class LyricSettings(
    val blur: Boolean = false,
    val fontSizeSp: Int = 32,
    val fontWeight: Int = 700,
    val spring: Boolean = true,
    val scale: Boolean = true,
    val wordFadeWidth: Float = 0.5f,
) {
    fun sanitized(): LyricSettings = copy(
        fontSizeSp = fontSizeSp.coerceIn(20, 48),
        fontWeight = fontWeight.coerceIn(400, 900),
        wordFadeWidth = wordFadeWidth.coerceIn(0.1f, 1f),
    )

    companion object {
        val DEFAULT = LyricSettings()
    }
}
