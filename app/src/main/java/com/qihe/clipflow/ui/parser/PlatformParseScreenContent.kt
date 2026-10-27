package com.qihe.clipflow.ui.parser

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.qihe.clipflow.data.api.model.ContentItem
import com.qihe.clipflow.data.repository.DouyinParseRoute
import com.qihe.clipflow.ui.components.DownloadOptionsCard
import com.qihe.clipflow.ui.components.DownloadProgressDialog
import com.qihe.clipflow.ui.components.GlassButton
import com.qihe.clipflow.ui.components.GlassCard
import com.qihe.clipflow.ui.components.GlassTextField
import com.qihe.clipflow.ui.components.ParseInfoCard
import com.qihe.clipflow.ui.component.LiquidButton
import com.qihe.clipflow.ui.component.LiquidButtonTint
import com.qihe.clipflow.ui.component.liquid.PROGRESSIVE_TOPBAR_CONTENT_START_DP
import com.qihe.clipflow.ui.icons.ClipFlowIcons

/** Shared parser-page layout. Platform screens only provide labels, color, and actions. */
@Composable
fun PlatformParseScreenContent(
    uiState: ParsePageUiState,
    placeholder: String,
    resultFallbackTitle: String,
    accent: Color,
    onUrlChange: (String) -> Unit,
    onClearOrPaste: (hasInput: Boolean) -> Unit,
    onParse: () -> Unit,
    onDownload: (ContentItem) -> Unit,
    onDownloadBackupUrl: ((String, String) -> Unit)? = null,
    parseRoute: DouyinParseRoute? = null,
    onParseRouteChange: ((DouyinParseRoute) -> Unit)? = null,
    onDismissDownloadDialog: (background: Boolean) -> Unit,
    onCancelDownload: (() -> Unit)? = null,
    /** 为 false 时隐藏通用下载项（B 站等需要专用合流下载的平台）。 */
    showDownloadOptions: Boolean = true,
    inputFooter: (@Composable () -> Unit)? = null,
    resultFooter: (@Composable () -> Unit)? = null,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = PROGRESSIVE_TOPBAR_CONTENT_START_DP.dp + 10.dp,
                bottom = 100.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "input") {
                PlatformParseInputCard(
                    inputUrl = uiState.inputUrl,
                    isParsing = uiState.isParsing,
                    placeholder = placeholder,
                    accent = accent,
                    onUrlChange = onUrlChange,
                    onClearOrPaste = onClearOrPaste,
                    onParse = onParse
                )
            }

            inputFooter?.let { footer ->
                item(key = "input_footer") { footer() }
            }

            uiState.error?.let { message ->
                item(key = "error") { ParseErrorCard(message) }
            }

            if (uiState.isParsing) {
                item(key = "loading") { ParseLoadingCard(accent) }
            }

            uiState.parseResult?.takeIf { it.isNotEmpty() }?.let { items ->
                item(key = "info_card") {
                    ParseInfoCard(
                        cover = uiState.parseCover,
                        title = uiState.parseTitle.ifEmpty { resultFallbackTitle },
                        desc = uiState.parseDesc,
                        authorName = uiState.authorName,
                        authorAvatar = uiState.authorAvatar,
                        contentType = uiState.contentType,
                        shareUrl = uiState.shareUrl,
                        stats = uiState.stats,
                        previewItems = items
                    )
                }
                if (showDownloadOptions) {
                    item(key = "download_card") {
                        DownloadOptionsCard(
                            items = items,
                            downloadStates = uiState.downloadStates,
                            onDownload = onDownload,
                            videoBackups = uiState.videoBackups,
                            onDownloadBackupUrl = onDownloadBackupUrl
                        )
                    }
                }
                resultFooter?.let { footer ->
                    item(key = "result_footer") { footer() }
                }
            }

            if (parseRoute != null && onParseRouteChange != null) {
                item(key = "parse_route") {
                    ParseRouteCard(
                        selectedRoute = parseRoute,
                        onRouteChange = onParseRouteChange
                    )
                }
            }

            item(key = "spacer") { Spacer(Modifier.height(20.dp)) }
        }

        if (uiState.showDownloadDialog && uiState.downloadingItemId != null) {
            DownloadProgressDialog(
                state = uiState.downloadStates[uiState.downloadingItemId],
                onDismiss = { onDismissDownloadDialog(false) },
                onBackground = { onDismissDownloadDialog(true) },
                onCancel = onCancelDownload,
                mediaType = uiState.parseResult
                    ?.firstOrNull { it.id == uiState.downloadingItemId }
                    ?.type
            )
        }
    }
}

@Composable
fun PlatformParseInputCard(
    inputUrl: String,
    isParsing: Boolean,
    placeholder: String,
    accent: Color,
    onUrlChange: (String) -> Unit,
    onClearOrPaste: (hasInput: Boolean) -> Unit,
    onParse: () -> Unit
) {
    GlassCard {
        Column {
            GlassTextField(
                value = inputUrl,
                onValueChange = onUrlChange,
                placeholder = placeholder,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val hasInput = inputUrl.isNotBlank()
                com.qihe.clipflow.ui.components.GlassIconButton(
                    icon = if (hasInput) ClipFlowIcons.Close else ClipFlowIcons.Paste,
                    contentDescription = if (hasInput) "清空" else "粘贴",
                    onClick = { onClearOrPaste(hasInput) },
                    size = 44.dp,
                )
                GlassButton(
                    text = if (isParsing) "解析中..." else "开始解析",
                    onClick = onParse,
                    enabled = !isParsing && hasInput,
                    containerColor = accent,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ParseErrorCard(message: String) {
    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = ClipFlowIcons.Error,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun ParseLoadingCard(accent: Color) {
    GlassCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator(modifier = Modifier.size(48.dp), color = accent)
            Spacer(Modifier.height(12.dp))
            Text(
                text = "正在解析链接...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
