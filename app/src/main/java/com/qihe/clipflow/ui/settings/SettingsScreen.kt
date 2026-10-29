package com.qihe.clipflow.ui.settings

import android.widget.Toast
import com.qihe.clipflow.BuildConfig
import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.navigation.BottomNavItem
import com.qihe.clipflow.navigation.Screen
import com.qihe.clipflow.navigation.bottomNavItems
import com.qihe.clipflow.navigation.orderedBottomNavItems
import com.qihe.clipflow.util.CacheCleaner
import com.qihe.clipflow.ui.components.ClipFlowSectionHeader
import com.qihe.clipflow.ui.components.GlassCard
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.components.withAdaptiveTitleShadow
import com.qihe.clipflow.ui.component.SecondaryPageSection
import com.qihe.clipflow.ui.component.secondaryPageEntrance
import com.qihe.clipflow.ui.component.clipFlowOverscroll
import com.qihe.clipflow.ui.component.LiquidButton
import com.qihe.clipflow.ui.components.GlassIconButton
import com.qihe.clipflow.ui.component.liquid.PROGRESSIVE_TOPBAR_CONTENT_START_DP
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class SettingsUiState(
    val savePath: String = "",
    val videoSavePath: String = "",
    val imageSavePath: String = "",
    val audioSavePath: String = "",
    val defaultPage: String = "home",
    val bottomBarOrder: List<String> = listOf("home", "video", "music"),
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = AppPreferences(application)

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState

    init {
        viewModelScope.launch {
            launch { prefs.savePath.collect { _uiState.value = _uiState.value.copy(savePath = it) } }
            launch { prefs.videoSavePath.collect { _uiState.value = _uiState.value.copy(videoSavePath = it) } }
            launch { prefs.imageSavePath.collect { _uiState.value = _uiState.value.copy(imageSavePath = it) } }
            launch { prefs.audioSavePath.collect { _uiState.value = _uiState.value.copy(audioSavePath = it) } }
            launch { prefs.defaultPage.collect { _uiState.value = _uiState.value.copy(defaultPage = it) } }
            launch { prefs.bottomBarOrder.collect { _uiState.value = _uiState.value.copy(bottomBarOrder = it) } }
        }
    }

    fun setSavePath(path: String) { viewModelScope.launch { prefs.setSavePath(path) } }
    fun setVideoSavePath(path: String) { viewModelScope.launch { prefs.setVideoSavePath(path) } }
    fun setImageSavePath(path: String) { viewModelScope.launch { prefs.setImageSavePath(path) } }
    fun setAudioSavePath(path: String) { viewModelScope.launch { prefs.setAudioSavePath(path) } }
    fun resetVideoSavePath() { viewModelScope.launch { prefs.setVideoSavePath("") } }
    fun resetImageSavePath() { viewModelScope.launch { prefs.setImageSavePath("") } }
    fun resetAudioSavePath() { viewModelScope.launch { prefs.setAudioSavePath("") } }
    fun setDefaultPage(page: String) { viewModelScope.launch { prefs.setDefaultPage(page) } }
    fun setBottomBarOrder(order: List<String>) { viewModelScope.launch { prefs.setBottomBarOrder(order) } }
    fun resetTutorial() { viewModelScope.launch { prefs.setTutorialShown(false) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    navController: NavHostController,
    viewModel: SettingsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cacheSize by remember { mutableStateOf(0L) }
    var clearingCache by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        cacheSize = withContext(Dispatchers.IO) { CacheCleaner.sizeBytes(context) }
    }

    val videoDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            context.contentResolver.takePersistableUriPermission(
                it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            viewModel.setVideoSavePath(it.toString())
        }
    }
    val imageDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            context.contentResolver.takePersistableUriPermission(
                it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            viewModel.setImageSavePath(it.toString())
        }
    }
    val audioDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            context.contentResolver.takePersistableUriPermission(
                it, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            viewModel.setAudioSavePath(it.toString())
        }
    }

    val pageScrollState = rememberScrollState()
    SecondaryPageSection(index = 0) {
        Column(
        modifier = Modifier
            .fillMaxSize()
            .clipFlowOverscroll(pageScrollState)
            .verticalScroll(pageScrollState)
            .padding(horizontal = 20.dp)
            .padding(top = PROGRESSIVE_TOPBAR_CONTENT_START_DP.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionHeader(title = "外观与播放")
        GlassCard(modifier = Modifier.fillMaxWidth().secondaryPageEntrance(0)) {
            SettingsLinkRow(
                icon = ClipFlowIcons.Palette,
                title = "壁纸与玻璃效果",
                subtitle = "壁纸、模糊、折射与显示风格",
                onClick = { navController.navigate(Screen.Personalization.route) },
            )
            SettingsDivider()
            SettingsLinkRow(
                icon = ClipFlowIcons.FileText,
                title = "播放器与歌词",
                subtitle = "AMLL 外观、背景与播放体验",
                onClick = { navController.navigate(Screen.LyricSettings.route) },
            )
        }

        SectionHeader(title = "导航")
        GlassCard(modifier = Modifier.fillMaxWidth().secondaryPageEntrance(1)) {
            Column {
                Text("启动后显示", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("home" to "主页", "video" to "视频", "music" to "音乐").forEach { (key, label) ->
                        val selected = uiState.defaultPage == key
                        LiquidButton(
                            onClick = { viewModel.setDefaultPage(key) },
                            modifier = Modifier.weight(1f),
                            tint = if (selected) MaterialTheme.colorScheme.primary else Color.Unspecified,
                            height = 40.dp,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                        ) {
                            Text(label, style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.Unspecified)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                SettingsDivider()
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("底栏顺序", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.weight(1f))
                    Text("长按拖动", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
                BottomBarOrderEditor(uiState.bottomBarOrder, viewModel::setBottomBarOrder)
            }
        }

        SectionHeader(title = "下载与存储")
        GlassCard(modifier = Modifier.fillMaxWidth().secondaryPageEntrance(2)) {
            Column {
                PathRow(ClipFlowIcons.Video, "视频保存位置",
                    rememberDestinationLabel(uiState.videoSavePath, "Movies/ClipFlow（默认）"),
                    { videoDirLauncher.launch(null) }, viewModel::resetVideoSavePath)
                SettingsDivider()
                PathRow(ClipFlowIcons.Image, "图片保存位置",
                    rememberDestinationLabel(uiState.imageSavePath, "Pictures/ClipFlow（默认）"),
                    { imageDirLauncher.launch(null) }, viewModel::resetImageSavePath)
                SettingsDivider()
                PathRow(ClipFlowIcons.Audio, "音乐保存位置",
                    rememberDestinationLabel(uiState.audioSavePath, "Music/ClipFlow（默认）"),
                    { audioDirLauncher.launch(null) }, viewModel::resetAudioSavePath)
                SettingsDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SettingsIcon(ClipFlowIcons.Delete)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("下载缓存", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        Text(if (clearingCache) "正在清理…" else CacheCleaner.formatSize(cacheSize),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LiquidButton(
                        onClick = {
                            clearingCache = true
                            scope.launch {
                                val freed = withContext(Dispatchers.IO) { CacheCleaner.clear(context) }
                                cacheSize = withContext(Dispatchers.IO) { CacheCleaner.sizeBytes(context) }
                                clearingCache = false
                                Toast.makeText(context,
                                    if (freed == null) "有下载任务进行中，暂不能清理" else "已清理 ${CacheCleaner.formatSize(freed)}",
                                    Toast.LENGTH_SHORT).show()
                            }
                        },
                        enabled = !clearingCache,
                        height = 40.dp,
                    ) { Text(if (clearingCache) "清理中" else "清理", style = MaterialTheme.typography.labelLarge) }
                }
            }
        }

        SectionHeader(title = "支持")
        GlassCard(modifier = Modifier.fillMaxWidth().secondaryPageEntrance(3)) {
            SettingsLinkRow(
                icon = ClipFlowIcons.Info,
                title = "关于 ClipFlow",
                subtitle = "版本、开源许可与使用须知",
                value = "v${BuildConfig.VERSION_NAME}",
                onClick = { navController.navigate(Screen.About.route) },
            )
            SettingsDivider()
            SettingsLinkRow(
                icon = ClipFlowIcons.Restore,
                title = "重新显示新手教程",
                subtitle = "下次解析成功后再次显示操作引导",
                onClick = {
                    viewModel.resetTutorial()
                    Toast.makeText(context, "已重置新手教程", Toast.LENGTH_SHORT).show()
                },
            )
        }
        Spacer(Modifier.height(12.dp))
    }
    }
}
@Composable
fun SectionHeader(title: String) {
    ClipFlowSectionHeader(
        title = title,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/**
 * Bottom-bar order editor: one horizontal strip that mirrors the real bottom
 * bar. Items are picked up with a long press and swap slots while dragging.
 */

internal fun orderTargetIndex(dragPosition: Float, lastIndex: Int): Int =
    dragPosition.roundToInt().coerceIn(0, lastIndex.coerceAtLeast(0))

@Composable
private fun BottomBarOrderEditor(
    order: List<String>,
    onOrderChange: (List<String>) -> Unit,
) {
    val normalized = remember(order) { orderedBottomNavItems(order).map { it.route } }
    val localOrder = remember { mutableStateListOf<String>().apply { addAll(normalized) } }
    var draggingRoute by remember { mutableStateOf<String?>(null) }
    var dragPosition by remember { mutableFloatStateOf(0f) }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(normalized) {
        if (draggingRoute == null && localOrder.toList() != normalized) {
            localOrder.clear()
            localOrder.addAll(normalized)
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 6.dp
        val trackPadding = 6.dp
        val itemCount = normalized.size.coerceAtLeast(1)
        val tileWidth = (maxWidth - trackPadding * 2 - gap * (itemCount - 1)) / itemCount
        val slotWidthPx = with(LocalDensity.current) { (tileWidth + gap).toPx() }

        fun moveItem(route: String, delta: Int) {
            val from = localOrder.indexOf(route)
            val target = (from + delta).coerceIn(0, localOrder.lastIndex)
            if (from >= 0 && target != from) {
                localOrder.removeAt(from)
                localOrder.add(target, route)
                onOrderChange(localOrder.toList())
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedRectangle(22.dp, RoundedCornerStyle.Continuous),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f),
        ) {
            Row(
                modifier = Modifier.padding(trackPadding),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                localOrder.forEachIndexed { index, route ->
                    val item = bottomNavItems.firstOrNull { it.route == route }
                        ?: return@forEachIndexed
                    key(route) {
                        BottomBarOrderTile(
                            item = item,
                            index = index,
                            dragging = draggingRoute == route,
                            dragTranslation = if (draggingRoute == route) {
                                (dragPosition - index) * slotWidthPx
                            } else {
                                0f
                            },
                            width = tileWidth,
                            slotWidthPx = slotWidthPx,
                            onDragStart = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                draggingRoute = route
                                dragPosition = localOrder.indexOf(route)
                                    .coerceAtLeast(0)
                                    .toFloat()
                            },
                            onDrag = { deltaX ->
                                if (draggingRoute == route) {
                                    dragPosition = (dragPosition + deltaX / slotWidthPx)
                                        .coerceIn(0f, localOrder.lastIndex.toFloat())
                                    val target = orderTargetIndex(dragPosition, localOrder.lastIndex)
                                    val current = localOrder.indexOf(route)
                                    if (current >= 0 && target != current) {
                                        localOrder.removeAt(current)
                                        localOrder.add(target, route)
                                    }
                                }
                            },
                            onDragEnd = {
                                if (draggingRoute == route) {
                                    draggingRoute = null
                                    onOrderChange(localOrder.toList())
                                }
                            },
                            onMoveLeft = if (index > 0) {
                                { moveItem(route, -1) }
                            } else {
                                null
                            },
                            onMoveRight = if (index < localOrder.lastIndex) {
                                { moveItem(route, 1) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomBarOrderTile(
    item: BottomNavItem,
    index: Int,
    dragging: Boolean,
    dragTranslation: Float,
    width: Dp,
    slotWidthPx: Float,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onMoveLeft: (() -> Unit)?,
    onMoveRight: (() -> Unit)?,
) {
    val shape = remember { RoundedRectangle(16.dp, RoundedCornerStyle.Continuous) }
    var previousIndex by remember { mutableIntStateOf(index) }
    var lastDragTranslation by remember { mutableFloatStateOf(0f) }
    var releasing by remember { mutableStateOf(false) }
    val settleOffset = remember { Animatable(0f) }
    val releaseOffset = remember { Animatable(0f) }
    val scale by animateFloatAsState(
        targetValue = if (dragging) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 700f),
        label = "bottomBarOrderTileScale",
    )

    SideEffect {
        if (dragging) lastDragTranslation = dragTranslation
    }

    LaunchedEffect(dragging) {
        if (dragging) {
            releasing = false
            settleOffset.snapTo(0f)
            releaseOffset.snapTo(0f)
        } else if (lastDragTranslation != 0f) {
            releasing = true
            releaseOffset.snapTo(lastDragTranslation)
            lastDragTranslation = 0f
            releaseOffset.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 560f),
            )
            releasing = false
        }
    }

    LaunchedEffect(index) {
        val delta = previousIndex - index
        previousIndex = index
        if (delta == 0) return@LaunchedEffect
        if (dragging) {
            // The dragged tile follows the finger directly; the parent keeps
            // dragPosition in slot units, so no extra compensation is needed.
            settleOffset.snapTo(0f)
        } else {
            settleOffset.snapTo(delta * slotWidthPx)
            settleOffset.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
            )
        }
    }

    Box(
        modifier = Modifier
            .width(width)
            .height(64.dp)
            .zIndex(if (dragging || releasing) 1f else 0f)
            .graphicsLayer {
                translationX = settleOffset.value + releaseOffset.value +
                    if (dragging) dragTranslation else 0f
                scaleX = scale
                scaleY = scale
                shadowElevation = if (dragging) 12.dp.toPx() else 0f
                this.shape = shape
                clip = false
            }
            .clip(shape)
            .background(
                if (dragging) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                } else {
                    Color.Transparent
                }
            )
            .pointerInput(item.route) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { onDragStart() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDrag(dragAmount.x)
                    },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd,
                )
            }
            .semantics(mergeDescendants = true) {
                contentDescription = "${item.label}，第 ${index + 1} 位，长按可拖动排序"
                customActions = listOfNotNull(
                    onMoveLeft?.let { move ->
                        CustomAccessibilityAction("左移") {
                            move()
                            true
                        }
                    },
                    onMoveRight?.let { move ->
                        CustomAccessibilityAction("右移") {
                            move()
                            true
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = item.selectedIcon,
                contentDescription = null,
                tint = if (dragging) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = if (dragging) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SettingsIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Surface(
        shape = RoundedRectangle(12.dp, RoundedCornerStyle.Continuous),
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.11f),
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SettingsLinkRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    value: String = "",
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIcon(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Icon(ClipFlowIcons.ChevronRight, null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 4.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f),
    )
}

@Composable
private fun rememberDestinationLabel(uri: String, defaultLabel: String): String {
    val context = LocalContext.current
    val label by produceState(initialValue = defaultLabel, key1 = uri) {
        value = if (uri.isBlank()) {
            defaultLabel
        } else {
            withContext(Dispatchers.IO) {
                val document = runCatching {
                    DocumentFile.fromTreeUri(context, uri.toUri())
                }.getOrNull()
                when {
                    document == null -> "自定义目录（不可用，请重新选择）"
                    !document.exists() -> "自定义目录（已不存在，请重新选择）"
                    !document.canWrite() -> "${document.name ?: "自定义目录"}（无写入权限）"
                    else -> document.name ?: "自定义目录"
                }
            }
        }
    }
    return label
}

@Composable
private fun PathRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    path: String,
    onCustomize: () -> Unit,
    onReset: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.Surface(
            shape = androidx.compose.foundation.shape.CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            modifier = Modifier.size(36.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            Text(
                path,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(6.dp))
        LiquidButton(
            onClick = onCustomize,
            modifier = Modifier.size(36.dp),
            surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(
                imageVector = ClipFlowIcons.FolderOpen,
                contentDescription = "自定义${label}保存目录",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        LiquidButton(
            onClick = onReset,
            modifier = Modifier.size(36.dp),
            surfaceColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(
                imageVector = ClipFlowIcons.Restore,
                contentDescription = "恢复${label}默认目录",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
