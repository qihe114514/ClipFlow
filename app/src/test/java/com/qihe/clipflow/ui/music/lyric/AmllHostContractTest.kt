package com.qihe.clipflow.ui.music.lyric

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AmllHostContractTest {
    private val host = File("../third_party/amll/host/main.js").readText()

    @Test
    fun normalPositionSyncDoesNotForceSeek() {
        val body = host.substringAfter("setPosition(value)").substringBefore("setPlaying(value)")
        assertTrue(body.contains("if (jumped && rendered) player.setCurrentTime(position, true)"))
        assertFalse(body.contains("player.setCurrentTime(position, jumped)"))
        assertTrue(body.contains("if (jumped && rendered) player.setCurrentTime(position, true)"))
        assertTrue(body.contains("if (jumped) position = next"))
    }

    @Test
    fun clickedOfficialLineIsUsedForSeeking() {
        assertTrue(host.contains("addEventListener(\"line-click\""))
        assertTrue(host.contains("event.line?.getLine?.().startTime"))
        assertFalse(host.contains("lines.find((item)"))
    }

    @Test
    fun lyricDomAndFrameLoopAreLazyAndRecentered() {
        assertTrue(host.contains("if (visible && !rendered)"))
        assertTrue(host.substringBefore("if (visible && !rendered)").contains("stopFrameLoop"))
        assertTrue(host.contains("lyricElement.remove()"))
        assertTrue(host.contains("player.resetScroll()"))
        assertTrue(host.contains("player.dispose()"))
    }
}
