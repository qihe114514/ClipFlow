package com.qihe.clipflow.ui.music.lyric

import android.os.Build
import com.qihe.clipflow.data.preferences.AppPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * 歌词渲染档位。
 *
 * AMLL 那一套（逐字渐变 + 每行缩放/模糊 + 平滑滚动）每帧都要重新排版整屏文字，
 * 在中低端机上会掉帧；普通版只做「当前行整行高亮 + 简单滚动」，几乎不耗性能。
 *
 * 默认按 CPU 档位自动挑，用户也可以在设置里强制指定。
 */
enum class LyricRenderMode(val key: String, val label: String) {
    /** 跟随设备性能自动选择。 */
    AUTO("auto", "自动"),

    /** AMLL 精细歌词。 */
    AMLL("amll", "AMLL 歌词"),

    /** 普通歌词：整行高亮，性能开销极低。 */
    PLAIN("plain", "普通歌词");

    companion object {
        fun fromKey(key: String?): LyricRenderMode =
            entries.firstOrNull { it.key == key } ?: AUTO
    }
}

/**
 * 设备性能档位，只用于决定歌词渲染方式。
 *
 * 判定依据是 CPU 核心数与最高主频：这两项在 Android 上无需权限即可读取，
 * 比 `Build.MODEL` 白名单稳定得多，也不会因为新机型上市而失效。
 */
enum class DevicePerformance { HIGH, MID, LOW }

object DevicePerformanceDetector {

    /** 高端阈值：8 核且最高主频 ≥ 2.4GHz（近年旗舰与次旗舰都在此之上）。 */
    private const val HIGH_CORE_COUNT = 8
    private const val HIGH_MAX_KHZ = 2_400_000

    /** 低端阈值：≤4 核，或最高主频 < 1.8GHz。 */
    private const val LOW_CORE_COUNT = 4
    private const val LOW_MAX_KHZ = 1_800_000

    fun detect(): DevicePerformance = classify(
        coreCount = Runtime.getRuntime().availableProcessors(),
        maxFrequencyKhz = maxCpuFrequencyKhz(),
        isLowRamDevice = false,
    )

    /**
     * 纯函数，便于单测。
     *
     * @param maxFrequencyKhz 0 表示读不到主频（部分设备限制访问），此时只看核数。
     */
    internal fun classify(coreCount: Int, maxFrequencyKhz: Int, isLowRamDevice: Boolean): DevicePerformance {
        if (isLowRamDevice) return DevicePerformance.LOW
        if (maxFrequencyKhz > 0) {
            if (coreCount >= HIGH_CORE_COUNT && maxFrequencyKhz >= HIGH_MAX_KHZ) {
                return DevicePerformance.HIGH
            }
            if (coreCount <= LOW_CORE_COUNT || maxFrequencyKhz < LOW_MAX_KHZ) {
                return DevicePerformance.LOW
            }
            return DevicePerformance.MID
        }
        return when {
            coreCount >= HIGH_CORE_COUNT -> DevicePerformance.HIGH
            coreCount <= LOW_CORE_COUNT -> DevicePerformance.LOW
            else -> DevicePerformance.MID
        }
    }

    /**
     * 读取最高主频（kHz）。
     *
     * `/sys/devices/system/cpu/cpuN/cpufreq/cpuinfo_max_freq` 在多数设备可读；
     * Android 8+ 上部分厂商会限制访问，此时返回 0 交给核数兜底。
     */
    private fun maxCpuFrequencyKhz(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return 0
        var max = 0
        val cores = Runtime.getRuntime().availableProcessors()
        for (index in 0 until cores) {
            val file = java.io.File("/sys/devices/system/cpu/cpu$index/cpufreq/cpuinfo_max_freq")
            val value = runCatching {
                if (file.canRead()) file.readText().trim().toIntOrNull() ?: 0 else 0
            }.getOrDefault(0)
            if (value > max) max = value
        }
        return max
    }
}

/** 把设置里的模式解析成实际要用的渲染方式。 */
internal fun resolveLyricRenderMode(
    mode: LyricRenderMode,
    performance: DevicePerformance,
): LyricRenderMode = when (mode) {
    LyricRenderMode.AUTO -> when (performance) {
        DevicePerformance.HIGH -> LyricRenderMode.AMLL
        // 中端机默认也给 AMLL：AMLL 只在逐字歌词且播放时才逐帧重排，
        // 普通行级歌词会走同一条轻量分支，实际开销可控。
        DevicePerformance.MID -> LyricRenderMode.AMLL
        DevicePerformance.LOW -> LyricRenderMode.PLAIN
    }
    else -> mode
}

/** 设置项读写。 */
fun AppPreferences.lyricRenderModeFlow(): Flow<LyricRenderMode> =
    lyricRenderMode.map { LyricRenderMode.fromKey(it) }
