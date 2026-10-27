package com.qihe.clipflow.ui.music.lyric

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 歌词渲染档位选择。
 *
 * 这两条规则直接决定用户在低端机上会不会掉帧，值得钉住：
 * 自动模式下只有「入门」设备退回普通歌词。
 */
class LyricRenderModeTest {

    @Test
    fun highPerformanceDeviceUsesAmll() {
        assertEquals(
            LyricRenderMode.AMLL,
            resolveLyricRenderMode(LyricRenderMode.AUTO, DevicePerformance.HIGH),
        )
    }

    @Test
    fun midPerformanceDeviceUsesAmll() {
        assertEquals(
            LyricRenderMode.AMLL,
            resolveLyricRenderMode(LyricRenderMode.AUTO, DevicePerformance.MID),
        )
    }

    @Test
    fun lowPerformanceDeviceFallsBackToPlain() {
        assertEquals(
            LyricRenderMode.PLAIN,
            resolveLyricRenderMode(LyricRenderMode.AUTO, DevicePerformance.LOW),
        )
    }

    @Test
    fun explicitChoiceOverridesDeviceDetection() {
        assertEquals(
            LyricRenderMode.PLAIN,
            resolveLyricRenderMode(LyricRenderMode.PLAIN, DevicePerformance.HIGH),
        )
        assertEquals(
            LyricRenderMode.AMLL,
            resolveLyricRenderMode(LyricRenderMode.AMLL, DevicePerformance.LOW),
        )
    }

    @Test
    fun modeKeysRoundTrip() {
        LyricRenderMode.entries.forEach { mode ->
            assertEquals(mode, LyricRenderMode.fromKey(mode.key))
        }
        assertEquals(LyricRenderMode.AUTO, LyricRenderMode.fromKey(null))
        assertEquals(LyricRenderMode.AUTO, LyricRenderMode.fromKey("unknown"))
    }
}

class DevicePerformanceTest {

    @Test
    fun eightCoreHighClockIsHighEnd() {
        assertEquals(
            DevicePerformance.HIGH,
            DevicePerformanceDetector.classify(
                coreCount = 8,
                maxFrequencyKhz = 2_800_000,
                isLowRamDevice = false,
            ),
        )
    }

    @Test
    fun fourCoreDeviceIsLowEnd() {
        assertEquals(
            DevicePerformance.LOW,
            DevicePerformanceDetector.classify(
                coreCount = 4,
                maxFrequencyKhz = 2_800_000,
                isLowRamDevice = false,
            ),
        )
    }

    @Test
    fun lowClockIsLowEndEvenWithManyCores() {
        assertEquals(
            DevicePerformance.LOW,
            DevicePerformanceDetector.classify(
                coreCount = 8,
                maxFrequencyKhz = 1_500_000,
                isLowRamDevice = false,
            ),
        )
    }

    @Test
    fun lowRamFlagForcesLowEnd() {
        assertEquals(
            DevicePerformance.LOW,
            DevicePerformanceDetector.classify(
                coreCount = 8,
                maxFrequencyKhz = 2_800_000,
                isLowRamDevice = true,
            ),
        )
    }

    @Test
    fun sixCoresMidClockIsMidRange() {
        assertEquals(
            DevicePerformance.MID,
            DevicePerformanceDetector.classify(
                coreCount = 6,
                maxFrequencyKhz = 2_000_000,
                isLowRamDevice = false,
            ),
        )
    }

    @Test
    fun unknownClockFallsBackToCoreCount() {
        // 部分机型不让读 cpufreq，此时只看核数，不能一律判成低端。
        assertEquals(
            DevicePerformance.HIGH,
            DevicePerformanceDetector.classify(8, 0, false),
        )
        assertEquals(
            DevicePerformance.LOW,
            DevicePerformanceDetector.classify(4, 0, false),
        )
        assertEquals(
            DevicePerformance.MID,
            DevicePerformanceDetector.classify(6, 0, false),
        )
    }
}
