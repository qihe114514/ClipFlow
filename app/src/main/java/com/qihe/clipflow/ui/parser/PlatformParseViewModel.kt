package com.qihe.clipflow.ui.parser

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.qihe.clipflow.data.api.model.ContentItem
import com.qihe.clipflow.data.api.model.ContentType
import com.qihe.clipflow.data.api.model.DouyinStatistics
import com.qihe.clipflow.data.api.model.MediaInfo
import com.qihe.clipflow.data.api.model.VideoBackupItem

import com.qihe.clipflow.data.repository.BilibiliVideoDetails
import com.qihe.clipflow.data.repository.DouyinParseRoute
import com.qihe.clipflow.data.repository.PlatformMatcher
import com.qihe.clipflow.data.repository.SupportedPlatform
import com.qihe.clipflow.ui.components.DownloadPillState
import com.qihe.clipflow.util.BilibiliDownloadManager
import com.qihe.clipflow.util.DownloadForegroundService
import com.qihe.clipflow.util.DownloadNotifier
import com.qihe.clipflow.util.DownloadSessionTracker
import com.qihe.clipflow.util.DownloadState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class OneShotSourceUrl {
    private var consumedUrl: String? = null

    fun consume(sourceUrl: String?): String? {
        val url = sourceUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (url == consumedUrl) return null
        consumedUrl = url
        return url
    }

    fun reset() {
        consumedUrl = null
    }
}

internal fun scopeItemsToParseRequest(
    requestId: Long,
    items: List<ContentItem>
): List<ContentItem> = items.map { item ->
    item.copy(id = "$requestId:${item.id}")
}

data class ParsePageUiState(
    val inputUrl: String = "",
    val isParsing: Boolean = false,
    val parseResult: List<ContentItem>? = null,
    val parseTitle: String = "",
    val parseDesc: String = "",
    val parseCover: String = "",
    val authorName: String = "",
    val authorAvatar: String = "",
    val contentType: String = "",
    val shareUrl: String = "",
    val stats: DouyinStatistics? = null,
    val videoBackups: List<VideoBackupItem> = emptyList(),
    val parseRoute: DouyinParseRoute = DouyinParseRoute.PRIMARY,
    val isBackgroundDownload: Boolean = false,
    val error: String? = null,
    /** 合并入口下，最近一次解析命中的平台，用于结果卡片上的平台标签。 */
    val detectedPlatform: SupportedPlatform? = null,
    /** B 站解析出的分 P / 清晰度信息，仅当命中 B 站时有值。 */
    val bilibiliDetails: BilibiliVideoDetails? = null,
    /** 本视频已成功保存过的清晰度（按列表 index）。 */
    val bilibiliCompletedQualityIds: Set<Int> = emptySet(),
    /** B 站合成下载的独立进度（与通用 DownloadState 分开，避免与图片/视频混用）。 */
    val bilibiliDownload: DownloadState? = null,
    val showBilibiliDownloadDialog: Boolean = false,
    val downloadStates: Map<String, DownloadState> = emptyMap(),
    val showDownloadDialog: Boolean = false,
    val downloadingItemId: String? = null
)

/**
 * @param platform 固定平台解析页；为 null 表示合并入口，按链接自动识别平台。
 */
open class PlatformParseViewModel(
    application: Application,
    platform: SupportedPlatform?
) : AndroidViewModel(application) {

    private val parseSupport = ParseScreenSupport(
        application = application,
        scope = viewModelScope,
        platform = platform,
    )

    private val _uiState = MutableStateFlow(ParsePageUiState())
    val uiState: StateFlow<ParsePageUiState> = _uiState
    private val sourceUrlGate = OneShotSourceUrl()
    private var parseJob: Job? = null
    private var parseRequestId = 0L

    private val bilibiliDownloads by lazy { BilibiliDownloadManager(application) }

    val autoDetect: Boolean = platform == null

    init {
        viewModelScope.launch {
            parseSupport.downloadSession.collectLatest { session ->
                _uiState.update {
                    it.copy(
                        downloadStates = session.downloadStates,
                        showDownloadDialog = session.showDownloadDialog,
                        downloadingItemId = session.downloadingItemId,
                        isBackgroundDownload = session.isBackgroundDownload
                    )
                }
            }
        }
    }

    fun onUrlChange(url: String) {
        _uiState.update { it.copy(inputUrl = url, error = null) }
    }

    fun consumeSourceUrl(sourceUrl: String?): String? {
        return sourceUrlGate.consume(sourceUrl)
    }

    fun resetSourceGate() {
        sourceUrlGate.reset()
    }

    fun clearUrl() {
        parseRequestId++
        parseJob?.cancel()
        parseJob = null
        _uiState.value = ParsePageUiState(
            downloadStates = _uiState.value.downloadStates,
            showDownloadDialog = _uiState.value.showDownloadDialog,
            downloadingItemId = _uiState.value.downloadingItemId,
            isBackgroundDownload = _uiState.value.isBackgroundDownload,
            parseRoute = _uiState.value.parseRoute
        )
    }

    fun pasteFromClipboard() {
        parseSupport.readClipboardText().takeIf { it.isNotEmpty() }?.let(::onUrlChange)
    }

    fun setParseRoute(route: DouyinParseRoute) {
        val inputUrl = _uiState.value.inputUrl
        val routeChanged = _uiState.value.parseRoute != route
        _uiState.update { it.copy(parseRoute = route, error = null) }
        if (routeChanged && inputUrl.isNotBlank()) {
            parse(route)
        }
    }

    fun parse(routeOverride: DouyinParseRoute? = null) {
        val rawInput = _uiState.value.inputUrl
        if (rawInput.isBlank()) {
            _uiState.update { it.copy(error = parseSupport.emptyInputMessage()) }
            return
        }
        // 合并入口先做本地平台识别，给出明确的“不支持”提示而不是发一次注定失败的请求。
        if (autoDetect && !PlatformMatcher.supports(rawInput)) {
            _uiState.update { it.copy(error = parseSupport.unsupportedInputMessage()) }
            return
        }
        val requestId = ++parseRequestId
        val route = routeOverride ?: _uiState.value.parseRoute
        parseJob?.cancel()

        parseJob = viewModelScope.launch {
            // 失败时也要知道「按哪个平台解析的」，才能给出平台专属的错误文案。
            val targetPlatform = parseSupport.detectPlatform(rawInput)
            _uiState.update {
                it.copy(
                    isParsing = true,
                    error = null,
                    parseResult = null,
                    shareUrl = "",
                    stats = null,
                    videoBackups = emptyList(),
                    detectedPlatform = targetPlatform,
                )
            }

            // 抖音的「线路 2」必须真的走到备用解析器，否则 UI 显示线路 2 但结果仍来自线路 1。
            val result = parseSupport.parseDetected(rawInput, route)
            if (requestId != parseRequestId) return@launch

            result.fold(
                onSuccess = { detected ->
                    if (requestId == parseRequestId) {
                        val parsed = detected.result
                        _uiState.update {
                            it.copy(
                                isParsing = false,
                                parseResult = scopeItemsToParseRequest(requestId, parsed.items),
                                parseTitle = parsed.title,
                                parseDesc = parsed.desc,
                                parseCover = parsed.cover,
                                authorName = parsed.authorName,
                                authorAvatar = parsed.authorAvatar,
                                contentType = parsed.contentType,
                                shareUrl = parsed.shareUrl,
                                stats = parsed.stats,
                                videoBackups = parsed.videoBackups,
                                detectedPlatform = detected.platform,
                                bilibiliDetails = parsed.bilibili,
                                bilibiliCompletedQualityIds = emptySet(),
                            )
                        }
                        val platformKey = com.qihe.clipflow.data.repository.PlatformRegistry
                            .descriptor(detected.platform).historyKey
                        parseSupport.saveHistory(platformKey, detected.normalizedInput, parsed)
                    }
                },
                onFailure = { error ->
                    if (requestId == parseRequestId) {
                        val platformKey = targetPlatform?.let {
                            com.qihe.clipflow.data.repository.PlatformRegistry.descriptor(it).historyKey
                        }
                        _uiState.update {
                            it.copy(
                                isParsing = false,
                                error = parseSupport.userMessage(error, platformKey)
                            )
                        }
                    }
                }
            )
        }
    }

    fun downloadItem(item: ContentItem) {
        parseSupport.startDownload(item)
    }

    // ==================== B 站分 P / 清晰度（合并入口内） ====================

    fun detectedBilibiliDetails(): BilibiliVideoDetails? = _uiState.value.bilibiliDetails

    /** 切换分 P：沿用 B 站规范链接（?p=n），重新走一次解析。 */
    fun selectBilibiliPart(index: Int) {
        val bvid = _uiState.value.bilibiliDetails?.bvid ?: return
        val url = "https://www.bilibili.com/video/$bvid" + if (index > 0) "?p=${index + 1}" else ""
        _uiState.update { it.copy(inputUrl = url) }
        parse()
    }

    private var bilibiliDownloadJob: Job? = null
    private var bilibiliNotificationKey: String? = null

    fun downloadBilibiliQuality(qualityIndex: Int) {
        val state = _uiState.value
        val details = state.bilibiliDetails ?: return
        val quality = details.qualities.getOrNull(qualityIndex) ?: return
        if (quality.audioUrls.isEmpty()) {
            _uiState.update { it.copy(error = "当前清晰度缺少音频，无法合成 MP4") }
            return
        }
        bilibiliDownloadJob?.cancel()
        bilibiliDownloadJob = viewModelScope.launch {
            DownloadPillState.hide()
            _uiState.update { it.copy(bilibiliDownload = null, showBilibiliDownloadDialog = true, error = null) }
            val key = "bilibili_${System.currentTimeMillis()}"
            bilibiliNotificationKey = key
            val app = getApplication<Application>()
            val title = state.parseTitle.ifBlank { "B 站视频" }
            DownloadSessionTracker.begin(key)
            DownloadForegroundService.start(app)
            bilibiliDownloads.download(quality.streamUrls, quality.audioUrls, title) { progress ->
                _uiState.update { it.copy(bilibiliDownload = progress) }
                when {
                    progress.isDownloading -> DownloadSessionTracker.update(progress.progress, progress.speedText)
                    progress.isComplete -> {
                        DownloadSessionTracker.finish(key)
                        DownloadNotifier.complete(app, key, title)
                        _uiState.update {
                            it.copy(bilibiliCompletedQualityIds = it.bilibiliCompletedQualityIds + qualityIndex)
                        }
                        bilibiliNotificationKey = null
                    }
                    progress.error != null -> {
                        DownloadSessionTracker.finish(key)
                        DownloadNotifier.cancel(app, key)
                        bilibiliNotificationKey = null
                    }
                }
            }.onFailure { error ->
                DownloadSessionTracker.finish(key)
                DownloadNotifier.cancel(app, key)
                bilibiliNotificationKey = null
                DownloadPillState.hide()
                _uiState.update {
                    it.copy(error = error.message ?: "下载或合成失败，请稍后重试")
                }
            }
        }
    }

    fun cancelBilibiliDownload() {
        bilibiliDownloadJob?.cancel()
        bilibiliDownloadJob = null
        bilibiliNotificationKey?.let {
            DownloadSessionTracker.finish(it)
            DownloadNotifier.cancel(getApplication(), it)
        }
        bilibiliNotificationKey = null
        DownloadPillState.hide()
        _uiState.update { it.copy(bilibiliDownload = null, showBilibiliDownloadDialog = false) }
    }

    fun dismissBilibiliDownload() {
        DownloadPillState.hide()
        _uiState.update { it.copy(bilibiliDownload = null, showBilibiliDownloadDialog = false) }
    }

    /** 把 B 站合成下载转到后台：关闭对话框，用全局下载药丸展示进度。 */
    fun backgroundBilibiliDownload() {
        val active = _uiState.value.bilibiliDownload?.takeIf { it.isDownloading } ?: return
        _uiState.update { it.copy(showBilibiliDownloadDialog = false) }
        DownloadPillState.sourceRoute = "bilibili"
        DownloadPillState.show(active.progress, active.speedText) {
            DownloadPillState.hide()
            _uiState.update { it.copy(showBilibiliDownloadDialog = true) }
        }
    }

    fun downloadBackupUrl(url: String, label: String) {
        downloadItem(
            ContentItem(
                id = "backup_${System.currentTimeMillis()}",
                type = ContentType.VIDEO,
                url = url,
                description = label,
                mediaInfo = MediaInfo(format = "MP4")
            )
        )
    }

    fun cancelDownload() {
        parseSupport.cancelDownload(_uiState.value.downloadingItemId)
    }

    fun dismissDownloadDialog(background: Boolean = false) {
        parseSupport.dismissDownloadDialog(background)
    }
}
