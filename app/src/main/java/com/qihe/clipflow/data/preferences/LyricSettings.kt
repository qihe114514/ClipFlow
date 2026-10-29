package com.qihe.clipflow.data.preferences

enum class PlayerBackgroundMode(val persistedValue: String) {
    COVER_BLUR("cover_blur"),
    FLUID("fluid"),
    ;

    companion object {
        fun fromPersisted(value: String?): PlayerBackgroundMode =
            entries.firstOrNull { it.persistedValue == value } ?: COVER_BLUR
    }
}

data class LyricSettings(
    val blur: Boolean = true,
    val fontSizeSp: Int = 24,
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
