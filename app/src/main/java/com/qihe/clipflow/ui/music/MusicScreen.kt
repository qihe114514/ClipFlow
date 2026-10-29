package com.qihe.clipflow.ui.music

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.kyant.shapes.RoundedCornerStyle
import com.kyant.shapes.RoundedRectangle
import com.qihe.clipflow.data.music.MusicCollection
import com.qihe.clipflow.data.music.MusicTrack
import com.qihe.clipflow.ui.component.LiquidButton
import com.qihe.clipflow.ui.component.liquid.PROGRESSIVE_TOPBAR_CONTENT_START_DP
import com.qihe.clipflow.ui.components.GlassButton
import com.qihe.clipflow.ui.components.GlassCard
import com.qihe.clipflow.ui.components.GlassIconButton
import com.qihe.clipflow.ui.components.GlassTextField
import com.qihe.clipflow.ui.components.rememberNotificationPermissionRequest
import com.qihe.clipflow.ui.icons.ClipFlowIcons
import com.qihe.clipflow.ui.theme.NeteaseAccent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 音乐页。
 *
 * 结构（自上而下）：
 * 1. 常驻搜索框：歌名 / 歌手 / 专辑名，或任意网易云链接。链接只「查看」内容，
 *    不会把歌单收藏到首页——收藏是加号的职责，两者意图不同。
 * 2. 未登录时一条登录提示。
 * 3. 歌单卡片墙：账号歌单在前、自己添加的在后，最后是液态玻璃加号按钮。
 * 4. 长按歌单：自己添加的可多选删除，所有歌单都可加本地备注名。
 */
@Composable
fun MusicScreen(
    sourceUrl: String? = null,
    /** 每次带参数导航都会变；用来在「同一个链接再点一次」时重新触发解析。 */
    sourceToken: String = "",
    viewModel: MusicViewModel = viewModel(
        viewModelStoreOwner = LocalContext.current as androidx.activity.ComponentActivity
    ),
) {
    val uiState by viewModel.uiState.collectAsState()
    val hasTrack by remember(viewModel) {
        viewModel.playerState.map { it.hasTrack }.distinctUntilChanged()
    }.collectAsState(initial = false)
    val currentTrackId by remember(viewModel) {
        viewModel.playerState.map { it.current?.id }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val playerError by remember(viewModel) {
        viewModel.playerState.map { it.error }.distinctUntilChanged()
    }.collectAsState(initial = null)
    val requestNotificationPermission = rememberNotificationPermissionRequest()
    var showLogin by remember { mutableStateOf(false) }

    // 通知权限（Android 13+）同时影响下载进度通知与媒体通知。
    // 只在下载时申请的话，从没下载过的用户永远看不到媒体通知。
    LaunchedEffect(uiState.batch.running) {
        if (uiState.batch.running) requestNotificationPermission()
    }
    LaunchedEffect(hasTrack) {
        if (hasTrack) requestNotificationPermission()
    }

    // 系统分享 / 历史记录带来的网易云链接：填进搜索框并直接解析。
    // 门控在 ViewModel 里，离开再回到本页不会重放，也不会挡住历史页的二次点击。
    LaunchedEffect(sourceUrl, sourceToken) {
        viewModel.consumeSourceUrl(sourceUrl)?.let { url ->
            viewModel.onInputChange(url)
            viewModel.submit()
        }
    }

    if (showLogin) {
        NeteaseLoginDialog(
            viewModel = viewModel,
            onDismiss = {
                showLogin = false
                viewModel.cancelQrPolling()
            },
            onLoggedIn = { showLogin = false },
        )
    }

    if (uiState.addDialogVisible) {
        AddPlaylistDialog(viewModel)
    }

    uiState.renamingPlaylist?.let { card ->
        RenamePlaylistDialog(
            card = card,
            input = uiState.renameInput,
            onInputChange = viewModel::onRenameInputChange,
            onConfirm = viewModel::confirmRename,
            onDismiss = viewModel::cancelRename,
        )
    }

    uiState.playlistMenuTarget?.let { card ->
        PlaylistActionMenu(
            card = card,
            onRename = { viewModel.startRename(card) },
            onSelect = { viewModel.enterSelectionFromMenu(card) },
            onSort = viewModel::enterSortMode,
            onDismiss = viewModel::closePlaylistMenu,
        )
    }

    if (uiState.sortMode) {
        PlaylistSortSheet(
            playlists = uiState.playlists,
            onMove = viewModel::movePlaylist,
            onDismiss = viewModel::exitSortMode,
        )
    }

    Box(Modifier.fillMaxSize()) {
        if (uiState.collection == null) {
            PlaylistHome(
                uiState = uiState,
                viewModel = viewModel,
                playerError = playerError,
                onLoginClick = { showLogin = true },
            )
        } else {
            CollectionTracks(uiState, viewModel, currentTrackId)
        }

        AnimatedVisibility(
            visible = uiState.batch.running || uiState.batch.message != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = 150.dp),
        ) {
            BatchProgressCard(
                batch = uiState.batch,
                onCancel = viewModel::cancelBatch,
                onDismiss = viewModel::dismissBatchMessage,
            )
        }
    }
}

/** 常驻搜索框。 */
@Composable
private fun SearchBar(uiState: MusicUiState, viewModel: MusicViewModel) {
    GlassCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassTextField(
                value = uiState.input,
                onValueChange = viewModel::onInputChange,
                placeholder = "搜索歌曲 / 歌手 / 专辑，或粘贴链接",
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            val hasInput = uiState.input.isNotBlank()
            GlassIconButton(
                icon = if (hasInput) ClipFlowIcons.Close else ClipFlowIcons.Paste,
                contentDescription = if (hasInput) "清空" else "粘贴",
                onClick = { if (hasInput) viewModel.clearInput() else viewModel.pasteFromClipboard() },
                size = 44.dp,
            )
            Spacer(Modifier.width(8.dp))
            GlassIconButton(
                icon = ClipFlowIcons.Music,
                contentDescription = "搜索",
                onClick = viewModel::submit,
                size = 44.dp,
            )
        }
    }
}

/** 歌单卡片墙。 */
@Composable
private fun PlaylistHome(
    uiState: MusicUiState,
    viewModel: MusicViewModel,
    playerError: String?,
    onLoginClick: () -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = PROGRESSIVE_TOPBAR_CONTENT_START_DP.dp + 10.dp,
            bottom = 170.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 搜索框永远在最上方。
        item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
            SearchBar(uiState, viewModel)
        }

        if (!uiState.isLoggedIn) {
            item(key = "login", span = { GridItemSpan(maxLineSpan) }) {
                LoginPromptCard(onLoginClick)
            }
        }

        if (uiState.playlistSelectionMode) {
            item(key = "selection", span = { GridItemSpan(maxLineSpan) }) {
                PlaylistSelectionBar(uiState, viewModel)
            }
        }

        uiState.playlistError?.let { message ->
            item(key = "playlist_error", span = { GridItemSpan(maxLineSpan) }) {
                MusicErrorCard(message, onRetry = viewModel::refreshAccountPlaylists)
            }
        }

        if (uiState.searching || uiState.playlistsLoading) {
            item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                MusicLoadingCard(
                    text = if (uiState.playlistsLoading && !uiState.searching) {
                        "正在获取账号歌单..."
                    } else {
                        "正在获取音乐数据..."
                    }
                )
            }
        }

        uiState.error?.let { message ->
            item(key = "error", span = { GridItemSpan(maxLineSpan) }) {
                MusicErrorCard(message, onRetry = viewModel::submit)
            }
        }

        playerError?.let { message ->
            item(key = "player_error", span = { GridItemSpan(maxLineSpan) }) {
                MusicErrorCard("播放失败：$message")
            }
        }

        // 搜索结果优先展示，避免被歌单盖住。
        if (uiState.results.isNotEmpty()) {
            item(key = "result_header", span = { GridItemSpan(maxLineSpan) }) {
                ResultHeader(uiState, viewModel)
            }
            // 批量操作栏必须在首页也出现：搜索结果里的行是可勾选的，
            // 没有这条栏的话勾选之后无处执行，用户只能一首一首点下载。
            item(key = "result_actions", span = { GridItemSpan(maxLineSpan) }) {
                ResultActionsBar(uiState, viewModel)
            }
            items(
                items = uiState.results,
                key = { track -> "result_${track.id}" },
                span = { GridItemSpan(maxLineSpan) },
            ) { track ->
                MusicTrackRow(
                    track = track,
                    selected = track.id in uiState.selectedIds,
                    downloaded = track.id in uiState.downloadedIds,
                    onClick = { viewModel.toggleSelect(track.id) },
                    onPlay = { viewModel.playTrack(track, uiState.results) },
                    onDownload = { viewModel.downloadTrack(track) },
                    onPlayNext = { viewModel.playNext(track) },
                )
            }
        } else {
            itemsIndexed(uiState.playlists, key = { _, card -> card.key }) { _, card ->
                PlaylistTile(
                    card = card,
                    selectionMode = uiState.playlistSelectionMode,
                    selected = card.id in uiState.selectedPlaylistIds,
                    onClick = {
                        if (uiState.playlistSelectionMode) {
                            viewModel.togglePlaylistSelection(card.id)
                        } else {
                            viewModel.openPlaylist(card)
                        }
                    },
                    onLongPress = {
                        if (!uiState.playlistSelectionMode) {
                            viewModel.openPlaylistMenu(card)
                        }
                    },
                    onRename = { viewModel.startRename(card) },
                )
            }
            // 加号永远排在最后。
            item(key = "add") {
                AddTile(onClick = { viewModel.showAddDialog(true) })
            }
        }
    }
}

@Composable
private fun LoginPromptCard(onLoginClick: () -> Unit) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = ClipFlowIcons.Account,
                contentDescription = null,
                tint = NeteaseAccent,
                modifier = Modifier.size(28.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "登录网易云音乐",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "登录后可读取你的歌单与收藏",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            GlassButton(text = "登录", onClick = onLoginClick, containerColor = NeteaseAccent)
        }
    }
}

/** 多选态操作条：全选 / 删除 / 退出。账号歌单不参与删除。 */
@Composable
private fun PlaylistSelectionBar(uiState: MusicUiState, viewModel: MusicViewModel) {
    GlassCard(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "已选 ${uiState.selectedPlaylistIds.size} 个",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            LiquidButton(
                onClick = viewModel::selectAllPlaylists,
                height = 32.dp,
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Text("全选", style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.width(6.dp))
            LiquidButton(
                onClick = viewModel::deleteSelectedPlaylists,
                enabled = uiState.deletableSelected.isNotEmpty(),
                height = 32.dp,
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) {
                Text("删除", style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.width(6.dp))
            GlassIconButton(
                icon = ClipFlowIcons.Close,
                contentDescription = "退出多选",
                onClick = viewModel::togglePlaylistSelectionMode,
                size = 32.dp,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistTile(
    card: PlaylistCard,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onRename: () -> Unit,
) {
    Column(
        modifier = Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongPress,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedRectangle(16.dp, RoundedCornerStyle.Continuous))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AsyncImage(
                model = card.coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (selected) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(NeteaseAccent.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ClipFlowIcons.Check,
                        contentDescription = "已选",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            // 账号歌单角标：提示它来自账号同步，不能删除。
            if (card.fromAccount) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedRectangle(8.dp, RoundedCornerStyle.Continuous))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "账号",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = card.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!selectionMode) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRename),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ClipFlowIcons.FileText,
                        contentDescription = "备注名",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        Text(
            text = buildString {
                if (card.trackCount > 0) append("${card.trackCount} 首")
                if (card.creator.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(card.creator)
                }
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 加号：液态玻璃按钮。 */
@Composable
private fun AddTile(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedRectangle(16.dp, RoundedCornerStyle.Continuous))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f)),
        contentAlignment = Alignment.Center,
    ) {
        LiquidButton(
            onClick = onClick,
            modifier = Modifier.size(64.dp),
            surfaceColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(
                imageVector = ClipFlowIcons.Plus,
                contentDescription = "添加歌单",
                tint = NeteaseAccent,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

/** 打开歌单后的曲目列表。 */
@Composable
private fun CollectionTracks(
    uiState: MusicUiState,
    viewModel: MusicViewModel,
    currentTrackId: Long?,
) {
    val collection = uiState.collection ?: return
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = PROGRESSIVE_TOPBAR_CONTENT_START_DP.dp + 10.dp,
            bottom = 170.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "search") { SearchBar(uiState, viewModel) }

        item(key = "header") {
            CollectionHeader(
                collection = collection,
                onBack = viewModel::closeCollection,
                onPlayAll = { viewModel.playCollection(collection) },
                onDownloadAll = viewModel::downloadAll,
            )
        }

        uiState.error?.let { message ->
            item(key = "error") { MusicErrorCard(message) }
        }

        if (uiState.searching) {
            item(key = "loading") { MusicLoadingCard() }
        }

        if (uiState.results.isNotEmpty()) {
            item(key = "actions") { ResultActionsBar(uiState, viewModel) }
            itemsIndexed(
                items = uiState.results,
                key = { _, track -> track.id },
            ) { _, track ->
                MusicTrackRow(
                    track = track,
                    selected = track.id in uiState.selectedIds,
                    downloaded = track.id in uiState.downloadedIds,
                    isPlaying = currentTrackId == track.id,
                    onClick = { viewModel.toggleSelect(track.id) },
                    onPlay = { viewModel.playTrack(track, uiState.results) },
                    onDownload = { viewModel.downloadTrack(track) },
                    onPlayNext = { viewModel.playNext(track) },
                )
            }
        }
    }
}

@Composable
private fun CollectionHeader(
    collection: MusicCollection,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onDownloadAll: () -> Unit,
) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = collection.coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedRectangle(14.dp, RoundedCornerStyle.Continuous)),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = collection.name.ifBlank { "歌单" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = listOfNotNull(
                        collection.creator.takeIf { it.isNotBlank() },
                        "${collection.tracks.size} 首"
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            GlassIconButton(
                icon = ClipFlowIcons.Back,
                contentDescription = "返回歌单",
                onClick = onBack,
                size = 36.dp,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LiquidButton(onClick = onPlayAll, modifier = Modifier.weight(1f)) {
                Icon(ClipFlowIcons.Play, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("播放全部", style = MaterialTheme.typography.labelLarge)
            }
            LiquidButton(onClick = onDownloadAll, modifier = Modifier.weight(1f), tint = NeteaseAccent) {
                Icon(ClipFlowIcons.Download, null, tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("下载全部", style = MaterialTheme.typography.labelLarge, color = Color.White)
            }
        }
    }
}

@Composable
private fun ResultHeader(uiState: MusicUiState, viewModel: MusicViewModel) {
    GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = ClipFlowIcons.Music,
                contentDescription = null,
                tint = NeteaseAccent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "搜索结果 ${uiState.results.size} 首",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            GlassIconButton(
                icon = ClipFlowIcons.Close,
                contentDescription = "关闭搜索结果",
                onClick = viewModel::clearInput,
                size = 32.dp,
            )
        }
    }
}

@Composable
private fun ResultActionsBar(uiState: MusicUiState, viewModel: MusicViewModel) {
    GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (uiState.hasSelection) {
                    "已选 ${uiState.selectedIds.size} / ${uiState.results.size}"
                } else {
                    "共 ${uiState.results.size} 首"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            LiquidButton(
                onClick = viewModel::selectAll,
                height = 34.dp,
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Text("全选", style = MaterialTheme.typography.labelMedium)
            }
            LiquidButton(
                onClick = viewModel::enqueueSelected,
                height = 34.dp,
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Text("加入队列", style = MaterialTheme.typography.labelMedium)
            }
            LiquidButton(
                onClick = viewModel::downloadSelected,
                enabled = !uiState.batch.running,
                height = 34.dp,
                tint = NeteaseAccent,
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) {
                Text(
                    text = if (uiState.batch.running) "下载中" else "批量下载",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun MusicTrackRow(
    track: MusicTrack,
    selected: Boolean,
    downloaded: Boolean,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onPlayNext: (() -> Unit)? = null,
    isPlaying: Boolean = false,
) {
    GlassCard(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedRectangle(10.dp, RoundedCornerStyle.Continuous)),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = track.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (selected) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(NeteaseAccent.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ClipFlowIcons.Check,
                            contentDescription = "已选",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = track.name.ifBlank { "未知歌曲" },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                    color = if (isPlaying) NeteaseAccent else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = track.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (downloaded) {
                Icon(
                    imageVector = ClipFlowIcons.CheckAll,
                    contentDescription = "已下载",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onPlay),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ClipFlowIcons.Play,
                    contentDescription = "播放",
                    tint = NeteaseAccent,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (onPlayNext != null) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onPlayNext),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = ClipFlowIcons.Playlist,
                        contentDescription = "下一首播放",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDownload),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = ClipFlowIcons.Download,
                    contentDescription = "下载",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun BatchProgressCard(
    batch: MusicBatchProgress,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (batch.running) ClipFlowIcons.Download else ClipFlowIcons.CheckAll,
                    contentDescription = null,
                    tint = NeteaseAccent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = when {
                        batch.running -> "正在下载 ${batch.currentTitle}"
                        else -> batch.message ?: "下载完成"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (batch.running) {
                    Text(
                        text = "${batch.finished}/${batch.total}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    GlassIconButton(
                        icon = ClipFlowIcons.Close,
                        contentDescription = "关闭",
                        onClick = onDismiss,
                        size = 32.dp,
                    )
                }
            }
            if (batch.running) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { batch.overall },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    color = NeteaseAccent,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = batch.speedText.ifBlank { "准备中" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    LiquidButton(onClick = onCancel, height = 30.dp) {
                        Text("取消", style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else if (batch.failed > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    // 具体原因已经在上面的 summary 里给出，这里不再猜测统一归因。
                    text = "有 ${batch.failed} 首未完成，具体原因见上方说明",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun MusicLoadingCard(text: String = "正在获取音乐数据...") {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.5.dp,
                color = NeteaseAccent,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MusicErrorCard(message: String, onRetry: (() -> Unit)? = null) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = ClipFlowIcons.Error,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                LiquidButton(onClick = onRetry, height = 30.dp) {
                    Text("重试", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
