package com.qihe.clipflow.ui.video

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.qihe.clipflow.data.api.model.ContentType
import com.qihe.clipflow.data.repository.BilibiliVideoDetails
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.data.repository.PlatformMatcher
import com.qihe.clipflow.data.repository.SupportedPlatform
import com.qihe.clipflow.ui.components.TutorialOverlay
import com.qihe.clipflow.ui.components.AppButton
import com.qihe.clipflow.ui.components.DownloadProgressDialog
import com.qihe.clipflow.ui.components.ContentGroup
import com.qihe.clipflow.ui.components.rememberNotificationPermissionRequest
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.parser.ParsePageUiState
import com.qihe.clipflow.ui.parser.PlatformParseScreenContent
import com.qihe.clipflow.ui.theme.BrandBlue
import com.qihe.clipflow.ui.theme.DouyinAccent
import com.qihe.clipflow.ui.theme.VideoTypeBadge
import com.qihe.clipflow.ui.theme.XiaohongshuAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 视频解析统一入口：抖音 / 小红书 / B 站共用一个粘贴框，按链接自动识别平台。
 */
@Composable
fun VideoScreen(
    sourceUrl: String? = null,
    viewModel: VideoParseViewModel = viewModel(
        viewModelStoreOwner = LocalContext.current as androidx.activity.ComponentActivity
    )
) {
    val uiState by viewModel.uiState.collectAsState()
    val requestNotificationPermission = rememberNotificationPermissionRequest()
    val detected = uiState.detectedPlatform ?: PlatformMatcher.detect(uiState.inputUrl)
    val accent = platformAccent(detected)

    val context = LocalContext.current
    val prefs = remember { AppPreferences(context) }
    val scope = rememberCoroutineScope()
    val tutorialShown by produceState(initialValue = true) { prefs.tutorialShown.collect { value = it } }
    var showTutorial by remember { mutableStateOf(false) }

    LaunchedEffect(sourceUrl) {
        viewModel.consumeSourceUrl(sourceUrl)?.let { url ->
            viewModel.onUrlChange(url)
            viewModel.parse()
        }
    }
    // 首次解析成功后再引导：空页面上弹引导会挡住用户第一步操作。
    LaunchedEffect(uiState.parseResult) {
        if (uiState.parseResult != null && !tutorialShown) {
            delay(600)
            showTutorial = true
        }
    }

    PlatformParseScreenContent(
        uiState = uiState,
        placeholder = "粘贴抖音 / 小红书 / B 站链接，自动识别...",
        resultFallbackTitle = "解析结果",
        accent = accent,
        onUrlChange = viewModel::onUrlChange,
        onClearOrPaste = { hasInput ->
            if (hasInput) viewModel.clearUrl() else viewModel.pasteFromClipboard()
        },
        onParse = viewModel::parse,
        // B 站是 DASH 音视频分离，必须下载后合流才有声；走专用下载，
        // 通用下载项在 B 站结果里隐藏，避免用户点到“无声视频”。
        onDownload = { item ->
            requestNotificationPermission()
            viewModel.downloadItem(item)
        },
        showDownloadOptions = detected != SupportedPlatform.BILIBILI,
        onDownloadBackupUrl = { url, label ->
            requestNotificationPermission()
            viewModel.downloadBackupUrl(url, label)
        },
        // 解析线路只在抖音下有意义（其它平台没有备用线路）。
        parseRoute = uiState.parseRoute.takeIf { detected == SupportedPlatform.DOUYIN },
        onParseRouteChange = viewModel::setParseRoute,
        onDismissDownloadDialog = viewModel::dismissDownloadDialog,
        onCancelDownload = viewModel::cancelDownload,
        inputFooter = { PlatformDetectHint(input = uiState.inputUrl, detected = detected) },
        resultFooter = {
            BilibiliOptions(
                uiState = uiState,
                details = uiState.bilibiliDetails,
                onSelectPart = viewModel::selectBilibiliPart,
                onDownloadQuality = {
                    requestNotificationPermission()
                    viewModel.downloadBilibiliQuality(it)
                },
            )
        },
    )

    val bilibiliDownload = uiState.bilibiliDownload
    if (uiState.showBilibiliDownloadDialog && bilibiliDownload != null) {
        DownloadProgressDialog(
            state = bilibiliDownload,
            onDismiss = viewModel::dismissBilibiliDownload,
            // 与旧 B 站页一致：合成下载可以转后台，由全局下载药丸接管显示。
            onBackground = { viewModel.backgroundBilibiliDownload() },
            onCancel = viewModel::cancelBilibiliDownload,
            mediaType = ContentType.VIDEO,
        )
    }

    if (showTutorial) {
        TutorialOverlay(
            onDismiss = {
                showTutorial = false
                scope.launch { prefs.setTutorialShown(true) }
            }
        )
    }
}

internal fun platformAccent(platform: SupportedPlatform?): Color = when (platform) {
    SupportedPlatform.DOUYIN -> DouyinAccent
    SupportedPlatform.XIAOHONGSHU -> XiaohongshuAccent
    SupportedPlatform.BILIBILI -> VideoTypeBadge
    null -> BrandBlue
}

internal fun platformLabel(platform: SupportedPlatform?): String = when (platform) {
    SupportedPlatform.DOUYIN -> "抖音"
    SupportedPlatform.XIAOHONGSHU -> "小红书"
    SupportedPlatform.BILIBILI -> "B 站"
    null -> ""
}

/** 输入框下方的识别提示：说明当前链接会自动交给哪个平台解析。 */
@Composable
private fun PlatformDetectHint(input: String, detected: SupportedPlatform?) {
    ContentGroup(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (detected != null) ClipFlowIcons.Check else ClipFlowIcons.Sparkles,
                contentDescription = null,
                tint = if (detected != null) platformAccent(detected) else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = when {
                    detected != null -> "已识别为${platformLabel(detected)}链接"
                    input.isBlank() -> "支持抖音 / 小红书 / B 站，粘贴链接即自动识别"
                    else -> "暂未识别到受支持的平台"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** B 站专属能力（分 P、可用清晰度）收进结果区；其它平台不显示。 */
@Composable
private fun BilibiliOptions(
    uiState: ParsePageUiState,
    details: BilibiliVideoDetails?,
    onSelectPart: (Int) -> Unit,
    onDownloadQuality: (Int) -> Unit,
) {
    if (details == null) return
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (details.parts.size > 1) {
            ContentGroup(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                Text("选集", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(details.parts) { index, part ->
                        AssistChip(
                            onClick = { onSelectPart(index) },
                            label = { Text("P${index + 1} ${part.title}".trim()) },
                        )
                    }
                }
            }
        }
        ContentGroup {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("可用清晰度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                details.qualities.forEachIndexed { index, quality ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = listOfNotNull(quality.label, quality.codec).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        if (index in uiState.bilibiliCompletedQualityIds) {
                            Text(
                                text = "已保存",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            AppButton(onClick = { onDownloadQuality(index) }) {
                                Text("下载 MP4")
                            }
                        }
                    }
                }
            }
        }
    }
}
