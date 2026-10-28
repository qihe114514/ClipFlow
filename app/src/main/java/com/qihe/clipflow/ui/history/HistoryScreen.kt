package com.qihe.clipflow.ui.history

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.qihe.clipflow.data.local.HistoryEntity
import com.qihe.clipflow.navigation.Screen
import com.qihe.clipflow.navigation.historyDestinationRoute
import com.qihe.clipflow.navigation.navigateToPrimary
import com.qihe.clipflow.ui.components.GlassCard
import com.qihe.clipflow.ui.components.GlassTextField
import com.qihe.clipflow.ui.components.TypeBadge
import com.qihe.clipflow.ui.components.DialogDangerButton
import com.qihe.clipflow.ui.components.DialogSecondaryButton
import com.qihe.clipflow.ui.components.GlassDialogActions
import com.qihe.clipflow.ui.components.GlassDialogCard
import com.qihe.clipflow.ui.components.GlassIconButton
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.component.LiquidButton
import com.qihe.clipflow.ui.component.SecondaryPageSection
import com.qihe.clipflow.ui.component.secondaryPageEntrance
import com.qihe.clipflow.ui.component.liquid.PROGRESSIVE_TOPBAR_CONTENT_START_DP
import com.qihe.clipflow.ui.video.VideoParseViewModel
import com.qihe.clipflow.ui.theme.DouyinAccent
import com.qihe.clipflow.ui.theme.XiaohongshuAccent
import java.util.*


private class HistoryViewModelFactory(
    private val initialTab: HistoryTab,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        val application = extras[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY]!!
        @Suppress("UNCHECKED_CAST")
        return HistoryViewModel(application, initialTab) as T
    }
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    navController: NavHostController,
    initialTab: HistoryTab = HistoryTab.VIDEO,
    viewModel: HistoryViewModel = viewModel(
        key = "history-${initialTab.key}",
        factory = HistoryViewModelFactory(initialTab),
    )
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }

    // Toast via snackbar
    LaunchedEffect(uiState.toastMessage) {
        uiState.toastMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearToast()
        }
    }

    // 导出启动器
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        uri?.let { viewModel.exportSelected(it) }
    }

    // 导入启动器
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            context.contentResolver.takePersistableUriPermission(it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            viewModel.importFromUri(it)
        }
    }

    SecondaryPageSection(index = 0) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
            .padding(top = PROGRESSIVE_TOPBAR_CONTENT_START_DP.dp)
    ) {

        // ========== 搜索 + 操作栏 ==========
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassTextField(
                value = uiState.searchQuery,
                onValueChange = { viewModel.onSearch(it) },
                placeholder = "搜索历史...",
                modifier = Modifier.weight(1f)
            )

            // 导入按钮
            GlassIconButton(
                icon = ClipFlowIcons.Upload,
                contentDescription = "导入",
                onClick = { importLauncher.launch(arrayOf("application/json")) },
                size = 44.dp,
            )

            // 选择模式切换
            GlassIconButton(
                icon = if (uiState.isSelectionMode) ClipFlowIcons.Close else ClipFlowIcons.CheckAll,
                contentDescription = "选择",
                onClick = { viewModel.toggleSelectionMode() },
                size = 44.dp,
            )
        }

        Spacer(Modifier.height(10.dp))

        // ========== 视频 / 音乐 分栏 ==========
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            HistoryTab.entries.forEach { tab ->
                val selected = uiState.tab == tab
                LiquidButton(
                    onClick = { viewModel.selectTab(tab) },
                    modifier = Modifier.weight(1f),
                    tint = if (selected) MaterialTheme.colorScheme.primary else Color.Unspecified,
                    height = 36.dp,
                    contentPadding = PaddingValues(horizontal = 4.dp),
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.Unspecified,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // ========== 选择模式操作栏 — 玻璃透明 ==========
        AnimatedVisibility(
            visible = uiState.isSelectionMode && uiState.selectedIds.isNotEmpty(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedRectangle(16.dp, RoundedCornerStyle.Continuous))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.4f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (uiState.selectedIds.size == uiState.items.size && uiState.items.isNotEmpty()) {
                        LiquidButton(onClick = { viewModel.clearSelection() }, modifier = Modifier.size(34.dp), contentPadding = PaddingValues(0.dp)) {
                            Icon(ClipFlowIcons.CheckAll, "取消全选", Modifier.size(18.dp))
                        }
                    } else {
                        LiquidButton(onClick = { viewModel.selectAll() }, modifier = Modifier.size(34.dp), contentPadding = PaddingValues(0.dp)) {
                            Icon(ClipFlowIcons.CheckAll, "全选", Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "已选 ${uiState.selectedIds.size} 项",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium
                    )
                }

                LiquidButton(
                    onClick = { viewModel.requestDelete() },
                    modifier = Modifier.size(32.dp),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(ClipFlowIcons.Delete, "删除", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // ========== 导出按钮（选择模式下） ==========
        if (uiState.isSelectionMode && uiState.selectedIds.isNotEmpty()) {
            LiquidButton(
                onClick = { exportLauncher.launch("clipflow_history.json") },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(ClipFlowIcons.FileDown, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("导出选中记录")
            }
            Spacer(Modifier.height(4.dp))
        }

        // ========== 历史列表 ==========
        if (uiState.items.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(ClipFlowIcons.History, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
                    Spacer(Modifier.height(16.dp))
                    Text(
                        if (uiState.searchQuery.isNotEmpty()) {
                            "没有匹配的记录"
                        } else if (uiState.tab == HistoryTab.MUSIC) {
                            "暂无音乐记录"
                        } else {
                            "暂无视频记录"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                    if (uiState.searchQuery.isEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text("解析过的链接会自动保存在这里", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(top = 8.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val groupedItems = uiState.items.groupBy { formatDateHeader(it.timestamp) }
                var animationIndex = 1
                groupedItems.forEach { (dateHeader, items) ->
                    item(key = "header_$dateHeader") {
                        Text(
                            dateHeader,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                    items(items = items, key = { it.id }) { item ->
                        val entranceIndex = animationIndex++.coerceAtMost(5)
                        HistoryItemCard(
                            item = item,
                            isSelectionMode = uiState.isSelectionMode,
                            isSelected = item.id in uiState.selectedIds,
                            onTap = {
                                if (uiState.isSelectionMode) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.toggleItemSelection(item.id)
                                } else {
                                    // 重置一次性链接门控，确保用户主动点击的历史记录能再次触发解析。
                                    // 视频与音乐各有一份门控，两个都要清。
                                    val activity = context as? ComponentActivity
                                    activity?.let {
                                        ViewModelProvider(it)[VideoParseViewModel::class.java]
                                            .resetSourceGate()
                                        ViewModelProvider(it)[com.qihe.clipflow.ui.music.MusicViewModel::class.java]
                                            .resetSourceGate()
                                    }
                                    navController.navigateToPrimary(
                                        historyDestinationRoute(item.platform, item.url)
                                    )
                                }
                            },
                            onLongPress = {
                                if (!uiState.isSelectionMode) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.toggleSelectionMode()
                                    viewModel.toggleItemSelection(item.id)
                                }
                            },
                            modifier = Modifier.secondaryPageEntrance(entranceIndex),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        SnackbarHost(hostState = snackbarHostState)
    }
    }

    // ========== 删除确认弹窗 ==========
    if (uiState.showDeleteConfirm) {
        Dialog(onDismissRequest = { viewModel.cancelDelete() }) {
            GlassDialogCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = ClipFlowIcons.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("确认删除", style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "确定要删除选中的 ${uiState.selectedIds.size} 条记录吗？此操作不可撤销。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(22.dp))
                GlassDialogActions {
                    DialogSecondaryButton(text = "取消", onClick = { viewModel.cancelDelete() })
                    DialogDangerButton(text = "删除", onClick = { viewModel.confirmDelete() })
                }
            }
        }
    }
}


private fun formatDateHeader(timestamp: Long): String {
    val zone = java.time.ZoneId.systemDefault()
    val date = java.time.Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
    val today = java.time.LocalDate.now(zone)
    val formatter = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault())
    return when {
        date == today -> "今天"
        date == today.minusDays(1) -> "昨天"
        !date.isBefore(today.minusDays(6)) && !date.isAfter(today) ->
            date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.CHINESE)
        else -> date.format(formatter)
    }
}
