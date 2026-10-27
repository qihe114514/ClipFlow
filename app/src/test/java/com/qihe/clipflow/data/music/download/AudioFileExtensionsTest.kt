package com.qihe.clipflow.data.music.download

import org.junit.Assert.assertEquals
import org.junit.Test

/** 扩展名必须跟随实际音频类型，否则非 MP3 会被存成 .mp3 且 ID3 写入失败。 */
class AudioFileExtensionsTest {

    @Test
    fun mpegMapsToMp3() {
        assertEquals(".mp3", AudioFileExtensions.of("audio/mpeg"))
        assertEquals(".mp3", AudioFileExtensions.of("audio/mp3"))
    }

    @Test
    fun mp4ContainerMapsToM4a() {
        assertEquals(".m4a", AudioFileExtensions.of("audio/mp4"))
        assertEquals(".m4a", AudioFileExtensions.of("audio/m4a"))
    }

    @Test
    fun losslessFormatsAreNotLabelledMp3() {
        assertEquals(".flac", AudioFileExtensions.of("audio/flac"))
        assertEquals(".ogg", AudioFileExtensions.of("audio/ogg"))
        assertEquals(".wav", AudioFileExtensions.of("audio/wav"))
        assertEquals(".aac", AudioFileExtensions.of("audio/aac"))
    }

    @Test
    fun unknownOrBlankFallsBackToMp3() {
        assertEquals(".mp3", AudioFileExtensions.of(""))
        assertEquals(".mp3", AudioFileExtensions.of("application/octet-stream"))
    }
}
