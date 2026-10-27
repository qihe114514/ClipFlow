package com.qihe.clipflow.ui.parser

import android.app.Application
import android.content.ClipboardManager
import com.qihe.clipflow.data.api.model.ContentItem
import com.qihe.clipflow.data.local.AppDatabase
import com.qihe.clipflow.data.repository.DetectedParse
import com.qihe.clipflow.data.repository.HistoryRepository
import com.qihe.clipflow.data.repository.HistorySaver
import com.qihe.clipflow.data.repository.ParseErrorKind
import com.qihe.clipflow.data.repository.ParseException
import com.qihe.clipflow.data.repository.ParseFailure
import com.qihe.clipflow.data.repository.ParseRepository
import com.qihe.clipflow.data.repository.ParseResult
import com.qihe.clipflow.data.repository.PlatformMatcher
import com.qihe.clipflow.data.repository.PlatformRegistry
import com.qihe.clipflow.data.repository.DouyinParseRoute
import com.qihe.clipflow.data.repository.SupportedPlatform
import com.qihe.clipflow.util.DownloadCoordinator
import com.qihe.clipflow.util.DownloadSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow

/**
 * @param platform 固定平台（历史遗留的单平台页面使用）；为 null 时按链接自动识别，
 *   供合并后的视频解析入口使用。
 */
class ParseScreenSupport(
    private val application: Application,
    scope: CoroutineScope,
    private val platform: SupportedPlatform? = null,
    sourceRoute: String = platform?.let { PlatformRegistry.descriptor(it).historyKey } ?: "video",
) {
    private val parseRepository = ParseRepository()
    private val historySaver = HistorySaver(
        HistoryRepository(AppDatabase.getInstance(application).historyDao())
    )
    private val downloadCoordinator = DownloadCoordinator(
        context = application,
        sourceRoute = sourceRoute,
        scope = scope
    )

    val downloadSession: StateFlow<DownloadSessionState> = downloadCoordinator.session
    val fixedPlatform: SupportedPlatform? get() = platform

    fun readClipboardText(): String {
        val clipboard = application
            .getSystemService(Application.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip ?: return ""
        if (clip.itemCount <= 0) return ""
        return runCatching { clip.getItemAt(0)?.text?.toString().orEmpty() }.getOrDefault("")
    }

    fun emptyInputMessage(): String {
        return if (platform != null) {
            descriptorFor(platform).errorMessage(ParseFailure(ParseErrorKind.EMPTY_INPUT))
        } else {
            "请粘贴抖音 / 小红书 / B 站分享链接"
        }
    }

    /** 输入里没有可识别的平台域名时的提示。 */
    fun unsupportedInputMessage(): String =
        "未识别到支持的平台，请粘贴抖音、小红书或 B 站链接"

    fun normalizeInput(rawInput: String): String {
        val target = platform ?: PlatformMatcher.detect(rawInput)
            ?: return rawInput.trim()
        return parseRepository.normalize(target, rawInput)
    }

    suspend fun parse(
        rawInput: String,
        route: DouyinParseRoute = DouyinParseRoute.PRIMARY
    ): Result<ParseResult> {
        val target = platform
        return if (target != null) {
            parseRepository.parse(target, rawInput, route)
        } else {
            parseRepository.parseAuto(rawInput).map { it.result }
        }
    }

    /** 自动识别入口：返回命中的平台，便于把历史记录写到正确的 platform 键上。 */
    suspend fun parseDetected(rawInput: String): Result<DetectedParse> {
        val target = platform
        if (target != null) {
            val normalized = parseRepository.normalize(target, rawInput)
            return parseRepository.parse(target, normalized)
                .map { DetectedParse(target, normalized, it) }
        }
        return parseRepository.parseAuto(rawInput)
    }

    suspend fun saveHistory(
        platformKey: String,
        sourceUrl: String,
        result: ParseResult
    ) {
        val descriptor = descriptorForKey(platformKey)
        historySaver.save(
            platform = platformKey,
            sourceUrl = sourceUrl,
            result = result,
            defaultTitle = descriptor.defaultTitle(result),
            fallbackContentType = descriptor.fallbackContentType
        )
    }

    fun startDownload(item: ContentItem) {
        downloadCoordinator.startDownload(item)
    }

    fun cancelDownload(itemId: String?) {
        downloadCoordinator.cancel(itemId)
    }

    fun dismissDownloadDialog(background: Boolean) {
        downloadCoordinator.dismiss(background)
    }

    fun userMessage(error: Throwable, platformKey: String? = null): String {
        return if (error is ParseException) {
            val descriptor = platformKey?.let { runCatching { descriptorForKey(it) }.getOrNull() }
                ?: platform?.let { descriptorFor(it) }
            descriptor?.errorMessage(error.failure)
                ?: error.failure.detail
                ?: unsupportedInputMessage()
        } else {
            error.message ?: "解析失败"
        }
    }

    private fun descriptorFor(target: SupportedPlatform) = PlatformRegistry.descriptor(target)

    private fun descriptorForKey(platformKey: String) = when (platformKey) {
        "douyin" -> PlatformRegistry.descriptor(SupportedPlatform.DOUYIN)
        "xiaohongshu" -> PlatformRegistry.descriptor(SupportedPlatform.XIAOHONGSHU)
        "bilibili" -> PlatformRegistry.descriptor(SupportedPlatform.BILIBILI)
        else -> PlatformRegistry.descriptor(platform ?: SupportedPlatform.DOUYIN)
    }
}
