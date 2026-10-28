package com.qihe.clipflow.ui.music

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.qihe.clipflow.data.local.AppDatabase
import com.qihe.clipflow.data.local.HistoryEntity
import com.qihe.clipflow.data.music.MusicCollection
import com.qihe.clipflow.data.music.MusicLink
import com.qihe.clipflow.data.music.MusicLinkParser
import com.qihe.clipflow.data.music.MusicQuality
import com.qihe.clipflow.data.music.MusicRepository
import com.qihe.clipflow.data.music.MusicTrack
import com.qihe.clipflow.data.music.NeteaseAccount
import com.qihe.clipflow.data.music.NeteaseLoginClient
import com.qihe.clipflow.data.music.NeteaseQrCode
import com.qihe.clipflow.data.music.NeteaseQrStatus
import com.qihe.clipflow.data.music.NeteaseSessionStore
import com.qihe.clipflow.data.music.SavedPlaylist
import com.qihe.clipflow.data.music.download.MusicDownloadProgress
import com.qihe.clipflow.data.music.download.MusicDownloader
import com.qihe.clipflow.data.music.player.MusicPlayer
import com.qihe.clipflow.data.music.player.MusicPlayerHolder
import com.qihe.clipflow.data.music.player.PlayerUiState
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.data.repository.HistoryRepository
import com.qihe.clipflow.util.DownloadForegroundService
import com.qihe.clipflow.util.DownloadNotifier
import com.qihe.clipflow.util.DownloadSessionTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class MusicBatchProgress(
    val total: Int = 0,
    val finished: Int = 0,
    val failed: Int = 0,
    val currentTitle: String = "",
    val currentFraction: Float = 0f,
    val speedText: String = "",
    val running: Boolean = false,
    val message: String? = null,
) {
    val overall: Float
        get() = if (total <= 0) 0f else ((finished + currentFraction) / total).coerceIn(0f, 1f)
}

/**
 * 音乐页的歌单卡片。
 *
 * 账号歌单只能加本地备注，不能删除或改名——那会与下次同步冲突；
 * 自己添加的歌单可以删除、改名、排序。
 */
data class PlaylistCard(
    val id: Long,
    /** 展示名：有本地备注时用备注，否则用原始名。 */
    val name: String,
    val originalName: String,
    val coverUrl: String = "",
    val creator: String = "",
    val trackCount: Int = 0,
    val fromAccount: Boolean,
    val alias: String? = null,
    /** 专辑与歌单走不同接口，打开时必须区分。 */
    val isAlbum: Boolean = false,
) {
    val key: String get() = "playlist_$id"
}

data class MusicUiState(
    /** 常驻搜索框的内容：歌名 / 歌手 / 专辑名，或任何网易云链接。 */
    val input: String = "",
    val searching: Boolean = false,
    val results: List<MusicTrack> = emptyList(),
    /** 正在查看的歌单 / 专辑 / 搜索结果详情。 */
    val collection: MusicCollection? = null,
    val error: String? = null,
    val selectedIds: Set<Long> = emptySet(),
    val batch: MusicBatchProgress = MusicBatchProgress(),
    /** 已成功下载过的歌曲 id，用于列表上打勾。 */
    val downloadedIds: Set<Long> = emptySet(),
    /** 账号歌单 + 自己添加的歌单，已按用户排序合并。 */
    val playlists: List<PlaylistCard> = emptyList(),
    val playlistsLoading: Boolean = false,
    val account: NeteaseAccount? = null,
    /** 账号歌单加载失败原因（不影响自己添加的歌单）。 */
    val playlistError: String? = null,

    // ===== 添加歌单弹窗（只接受歌单 / 专辑链接） =====
    val addDialogVisible: Boolean = false,
    val addUrl: String = "",
    val addError: String? = null,
    val adding: Boolean = false,

    // ===== 歌单多选 / 改名 / 排序 =====
    val playlistSelectionMode: Boolean = false,
    val selectedPlaylistIds: Set<Long> = emptySet(),
    val renamingPlaylist: PlaylistCard? = null,
    val renameInput: String = "",
    /** 长按歌单后弹出的操作菜单目标。 */
    val playlistMenuTarget: PlaylistCard? = null,
    val sortMode: Boolean = false,
) {
    val hasSelection: Boolean get() = selectedIds.isNotEmpty()
    val isLoggedIn: Boolean get() = account != null
    /** 多选态下只有自己添加的歌单可删。 */
    val deletableSelected: Set<Long>
        get() = playlists.filter { !it.fromAccount && it.id in selectedPlaylistIds }.map { it.id }.toSet()
}

class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MusicRepository()
    private val loginClient = NeteaseLoginClient()
    private val downloader = MusicDownloader(application)
    private val preferences = AppPreferences(application)
    private val historyRepository = HistoryRepository(AppDatabase.getInstance(application).historyDao())
    private val player: MusicPlayer = MusicPlayerHolder.get(application)

    val playerState: StateFlow<PlayerUiState> = player.state

    private val _ui = MutableStateFlow(MusicUiState(account = NeteaseSessionStore.account()))
    val uiState: StateFlow<MusicUiState> = _ui

    private var searchJob: Job? = null
    private var downloadJob: Job? = null
    private var qrPollJob: Job? = null
    private var playlistJob: Job? = null

    /**
     * 一次性来源链接门控放在 ViewModel 里而不是 Composable 里。
     *
     * Composable 里的 remember 会随页面重建丢失，导致同一链接要么被重复消费、
     * 要么（从历史页二次点开时）被上一次的记录挡住。
     */
    private val sourceUrlGate = com.qihe.clipflow.ui.parser.OneShotSourceUrl()

    /** 自己添加的歌单（持久化）。 */
    private var savedPlaylists: List<SavedPlaylist> = emptyList()
    /** 歌单本地备注名：id -> 备注。 */
    private var playlistAliases: Map<String, String> = emptyMap()
    /** 用户拖拽出的排序：歌单 id 顺序。 */
    private var playlistOrder: List<Long> = emptyList()
    /** 账号同步来的歌单。 */
    private var accountCollections: List<MusicCollection> = emptyList()

    init {
        // 恢复本地歌单数据；账号歌单等登录态确定后再拉。
        viewModelScope.launch {
            preferences.musicPlaylists.collect { saved ->
                savedPlaylists = saved
                publishPlaylists()
            }
        }
        viewModelScope.launch {
            preferences.musicPlaylistAliases.collect { aliases ->
                playlistAliases = aliases
                publishPlaylists()
            }
        }
        viewModelScope.launch {
            preferences.musicPlaylistOrder.collect { order ->
                playlistOrder = order
                publishPlaylists()
            }
        }
        if (_ui.value.account != null) refreshAccountPlaylists()

        // 顶栏与音乐页是两个 Compose 作用域，登录态必须收敛到同一份存储：
        // 存储一变，这里就同步账号与歌单，避免「顶栏登录了页面还显示未登录」。
        viewModelScope.launch {
            NeteaseSessionStore.sessionFlow.collect { session ->
                val account = session?.account
                if (account?.userId == _ui.value.account?.userId) return@collect
                _ui.update { it.copy(account = account) }
                if (account != null) {
                    refreshAccountPlaylists()
                } else {
                    accountCollections = emptyList()
                    publishPlaylists()
                }
            }
        }
    }

    // ==================== 历史 ====================

    /**
     * 音乐解析历史与视频历史共用 history 表，用 platform = "music" 区分，
     * 历史页据此分成两个分栏。
     */
    private fun saveMusicHistory(
        url: String,
        title: String,
        coverUrl: String,
        creator: String,
        contentType: String,
    ) {
        if (url.isBlank() || title.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val existing = historyRepository.getByUrl(url)
                if (existing != null) {
                    historyRepository.updateTimestamp(url, System.currentTimeMillis())
                } else {
                    historyRepository.insert(
                        HistoryEntity(
                            url = url,
                            title = title,
                            platform = HISTORY_PLATFORM_MUSIC,
                            coverUrl = coverUrl.takeIf { it.isNotBlank() },
                            authorName = creator.takeIf { it.isNotBlank() },
                            contentType = contentType,
                        )
                    )
                }
            }
        }
    }

    private fun saveCollectionHistory(collection: MusicCollection) {
        saveMusicHistory(
            url = collection.shareUrl.ifBlank { "https://music.163.com/playlist?id=${collection.id}" },
            title = collection.name,
            coverUrl = collection.coverUrl,
            creator = collection.creator,
            contentType = "playlist",
        )
    }

    private fun saveTrackHistory(track: MusicTrack) {
        saveMusicHistory(
            url = track.shareUrl,
            title = track.name,
            coverUrl = track.coverUrl,
            creator = track.artists,
            contentType = "song",
        )
    }

    /** 消费一次「系统分享 / 历史记录」带来的链接；同一链接只生效一次。 */
    fun consumeSourceUrl(sourceUrl: String?): String? = sourceUrlGate.consume(sourceUrl)

    /** 历史页主动点击时重置门控，保证同一个链接还能再次打开。 */
    fun resetSourceGate() {
        sourceUrlGate.reset()
    }

    // ==================== 常驻搜索框 ====================

    fun onInputChange(value: String) {
        _ui.update { it.copy(input = value, error = null) }
    }

    fun clearInput() {
        searchJob?.cancel()
        searchJob = null
        _ui.update {
            it.copy(
                input = "",
                results = emptyList(),
                collection = null,
                error = null,
                selectedIds = emptySet(),
                searching = false,
            )
        }
    }

    fun pasteFromClipboard() {
        val clipboard = getApplication<Application>()
            .getSystemService(Application.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = clipboard.primaryClip ?: return
        if (clip.itemCount <= 0) return
        val text = runCatching { clip.getItemAt(0)?.text?.toString().orEmpty() }.getOrDefault("")
        if (text.isNotBlank()) onInputChange(text)
    }

    /**
     * 搜索框提交。
     *
     * - 链接（单曲 / 歌单 / 专辑）→ 只「查看」内容，不会加进我的歌单列表；
     *   要收藏请走加号弹窗，两者的意图不同，混在一起会让人误以为搜一下就收藏了。
     * - 纯文本 → 按关键词搜索歌曲。
     */
    fun submit() {
        val input = _ui.value.input.trim()
        if (input.isEmpty()) return
        when (val link = MusicLinkParser.parse(input)) {
            is MusicLink.Song -> loadSongById(link.id)
            is MusicLink.Playlist -> viewCollection(link.id, isAlbum = false)
            is MusicLink.Album -> viewCollection(link.id, isAlbum = true)
            null -> {
                if (MusicLinkParser.isShortLink(input)) resolveShortLinkAndView(input)
                else search(input)
            }
        }
    }

    fun search(keyword: String = _ui.value.input.trim()) {
        if (keyword.isBlank()) return
        searchJob?.cancel()
        _ui.update {
            it.copy(
                searching = true,
                error = null,
                results = emptyList(),
                collection = null,
                selectedIds = emptySet(),
            )
        }
        searchJob = viewModelScope.launch {
            repository.search(keyword, limit = 40).fold(
                onSuccess = { tracks ->
                    _ui.update {
                        it.copy(
                            searching = false,
                            results = tracks,
                            error = if (tracks.isEmpty()) "没有找到相关歌曲" else null,
                        )
                    }
                },
                onFailure = { error ->
                    _ui.update { it.copy(searching = false, error = error.message ?: "搜索失败") }
                }
            )
        }
    }

    private fun loadSongById(songId: Long) {
        searchJob?.cancel()
        _ui.update {
            it.copy(searching = true, error = null, selectedIds = emptySet(), results = emptyList(), collection = null)
        }
        searchJob = viewModelScope.launch {
            repository.songDetail(songId).fold(
                onSuccess = { track ->
                    saveTrackHistory(track)
                    _ui.update { it.copy(searching = false, results = listOf(track), collection = null) }
                },
                onFailure = { error ->
                    _ui.update { it.copy(searching = false, error = error.message ?: "加载歌曲失败") }
                }
            )
        }
    }

    /** 只查看，不加入歌单列表。 */
    private fun viewCollection(collectionId: Long, isAlbum: Boolean) {
        searchJob?.cancel()
        _ui.update {
            it.copy(searching = true, error = null, selectedIds = emptySet(), results = emptyList(), collection = null)
        }
        searchJob = viewModelScope.launch {
            val result = if (isAlbum) repository.album(collectionId) else repository.playlist(collectionId)
            result.fold(
                onSuccess = { collection ->
                    saveCollectionHistory(collection)
                    _ui.update {
                        it.copy(
                            searching = false,
                            collection = collection,
                            results = collection.tracks,
                            error = if (collection.tracks.isEmpty()) "这里没有可播放的歌曲" else null,
                        )
                    }
                },
                onFailure = { error ->
                    _ui.update { it.copy(searching = false, error = error.message ?: "加载失败") }
                }
            )
        }
    }

    /**
     * 163cn.tv 分享短链：跟随重定向后再按真实链接处理。
     *
     * 不能复用 viewCollection —— 它第一步就 cancel(searchJob)，
     * 会把正在执行的自己取消掉。
     */
    private fun resolveShortLinkAndView(input: String) {
        searchJob?.cancel()
        _ui.update {
            it.copy(searching = true, error = null, selectedIds = emptySet(), results = emptyList(), collection = null)
        }
        searchJob = viewModelScope.launch {
            val raw = MusicLinkParser.shortLinkUrl(input) ?: input
            val resolved = withContext(Dispatchers.IO) { MusicLinkParser.resolveShortLink(raw) }
            val link = MusicLinkParser.parse(resolved)
            if (link == null) {
                _ui.update { it.copy(searching = false, error = "无法解析这个网易云短链") }
                return@launch
            }
            val loaded = when (link) {
                is MusicLink.Song -> repository.songDetail(link.id).map { listOf(it) to null }
                is MusicLink.Playlist -> repository.playlist(link.id).map { it.tracks to it }
                is MusicLink.Album -> repository.album(link.id).map { it.tracks to it }
            }
            loaded.fold(
                onSuccess = { (tracks, collection) ->
                    collection?.let { saveCollectionHistory(it) }
                    _ui.update {
                        it.copy(
                            searching = false,
                            results = tracks,
                            collection = collection,
                            error = if (tracks.isEmpty()) "没有可播放的歌曲" else null,
                        )
                    }
                },
                onFailure = { error ->
                    _ui.update { it.copy(searching = false, error = error.message ?: "加载失败") }
                }
            )
        }
    }

    /** 打开歌单卡片。 */
    fun openPlaylist(card: PlaylistCard) {
        searchJob?.cancel()
        _ui.update {
            it.copy(
                searching = true,
                error = null,
                selectedIds = emptySet(),
                results = emptyList(),
                collection = MusicCollection(
                    id = card.id,
                    name = card.name,
                    coverUrl = card.coverUrl,
                    creator = card.creator,
                    trackCount = card.trackCount,
                ),
            )
        }
        searchJob = viewModelScope.launch {
            // 专辑与歌单走不同接口：一律用 playlist() 会让加号添加的专辑
            // 点开就报「歌单不存在」。
            //
            // 旧版本（4.5.0 之前）保存的条目没有 isAlbum 字段，反序列化后默认 false，
            // 会先按歌单去查并失败；这时再按专辑重试一次，让老数据也能打开。
            //
            // 重试只在「歌单接口明确说找不到」时进行，且不能吞掉协程取消——
            // 否则用户切到别的页面会看到「Job was cancelled」这样的假错误。
            var result = if (card.isAlbum) repository.album(card.id) else repository.playlist(card.id)
            if (!card.isAlbum && result.isFailure && result.exceptionOrNull()?.isNotFound() == true) {
                val retried = repository.album(card.id)
                if (retried.isSuccess) {
                    result = retried
                    // 记下类型，避免下次打开还要多打一次失败请求。
                    val updated = savedPlaylists.map { if (it.id == card.id) it.copy(isAlbum = true) else it }
                    savedPlaylists = updated
                    preferences.setMusicPlaylists(updated)
                }
            }
            result.fold(
                onSuccess = { loaded ->
                    saveCollectionHistory(loaded)
                    _ui.update {
                        it.copy(
                            searching = false,
                            collection = loaded,
                            results = loaded.tracks,
                            error = if (loaded.tracks.isEmpty()) "这里没有可播放的歌曲" else null,
                        )
                    }
                },
                onFailure = { error ->
                    _ui.update { it.copy(searching = false, error = error.message ?: "加载失败") }
                }
            )
        }
    }

    fun closeCollection() {
        _ui.update { it.copy(collection = null, results = emptyList(), selectedIds = emptySet(), error = null) }
    }

    // ==================== 添加歌单（加号弹窗） ====================

    fun showAddDialog(visible: Boolean) {
        _ui.update { it.copy(addDialogVisible = visible, addError = null, addUrl = if (visible) it.addUrl else "") }
    }

    fun onAddUrlChange(value: String) {
        _ui.update { it.copy(addUrl = value, addError = null) }
    }

    fun pasteAddUrl() {
        val clipboard = getApplication<Application>()
            .getSystemService(Application.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val text = runCatching {
            clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        }.getOrDefault("")
        if (text.isNotBlank()) onAddUrlChange(text)
    }

    /**
     * 加号弹窗提交：只接受歌单 / 专辑链接，解析成功后加入「我的歌单」。
     *
     * 这里刻意不支持关键词搜索——搜索是常驻搜索框的职责，
     * 加号只负责「把一个已有的歌单收藏到首页」。
     */
    fun addPlaylistByUrl() {
        val input = _ui.value.addUrl.trim()
        if (input.isEmpty()) {
            _ui.update { it.copy(addError = "请粘贴歌单或专辑链接") }
            return
        }
        if (_ui.value.adding) return
        _ui.update { it.copy(adding = true, addError = null) }
        viewModelScope.launch {
            val raw = if (MusicLinkParser.isShortLink(input)) {
                withContext(Dispatchers.IO) {
                    MusicLinkParser.shortLinkUrl(input)?.let { MusicLinkParser.resolveShortLink(it) } ?: input
                }
            } else {
                input
            }
            val link = MusicLinkParser.parse(raw)
            val loaded = when (link) {
                is MusicLink.Playlist -> repository.playlist(link.id)
                is MusicLink.Album -> repository.album(link.id)
                is MusicLink.Song -> Result.failure(IllegalArgumentException("这里是添加歌单 / 专辑，单曲请用搜索框"))
                null -> Result.failure(IllegalArgumentException("无法识别这条链接，请确认是歌单或专辑分享链接"))
            }
            loaded.fold(
                onSuccess = { collection ->
                    addSavedPlaylist(collection, isAlbum = link is MusicLink.Album)
                    _ui.update {
                        it.copy(adding = false, addDialogVisible = false, addUrl = "", addError = null)
                    }
                },
                onFailure = { error ->
                    _ui.update {
                        it.copy(adding = false, addError = error.message ?: "添加失败")
                    }
                }
            )
        }
    }

    private suspend fun addSavedPlaylist(collection: MusicCollection, isAlbum: Boolean) {
        val existing = savedPlaylists.firstOrNull { it.id == collection.id }
        val updated = if (existing != null) {
            // 已存在时只刷新元数据，保留用户原来的位置。
            savedPlaylists.map {
                if (it.id == collection.id) {
                    it.copy(
                        name = collection.name,
                        coverUrl = collection.coverUrl,
                        creator = collection.creator,
                        trackCount = collection.trackCount,
                        isAlbum = isAlbum,
                    )
                } else it
            }
        } else {
            savedPlaylists + SavedPlaylist(
                id = collection.id,
                name = collection.name,
                coverUrl = collection.coverUrl,
                creator = collection.creator,
                trackCount = collection.trackCount,
                shareUrl = collection.shareUrl,
                isAlbum = isAlbum,
            )
        }
        savedPlaylists = updated
        preferences.setMusicPlaylists(updated)
        publishPlaylists()
    }

    // ==================== 歌单多选 / 改名 / 排序 ====================

    /** 长按歌单打开操作菜单。 */
    fun openPlaylistMenu(card: PlaylistCard) {
        _ui.update { it.copy(playlistMenuTarget = card) }
    }

    fun closePlaylistMenu() {
        _ui.update { it.copy(playlistMenuTarget = null) }
    }

    /** 从菜单进入多选态，并预选当前歌单（账号歌单不可选，故忽略）。 */
    fun enterSelectionFromMenu(card: PlaylistCard) {
        _ui.update {
            it.copy(
                playlistMenuTarget = null,
                playlistSelectionMode = true,
                selectedPlaylistIds = if (card.fromAccount) emptySet() else setOf(card.id),
            )
        }
    }

    fun enterSortMode() {
        _ui.update { it.copy(playlistMenuTarget = null, sortMode = true, playlistSelectionMode = false) }
    }

    fun exitSortMode() {
        _ui.update { it.copy(sortMode = false) }
    }

    fun togglePlaylistSelectionMode() {
        _ui.update {
            it.copy(
                playlistSelectionMode = !it.playlistSelectionMode,
                selectedPlaylistIds = emptySet(),
            )
        }
    }

    fun togglePlaylistSelection(id: Long) {
        val card = _ui.value.playlists.firstOrNull { it.id == id } ?: return
        // 账号歌单不可删除，因此也不参与多选删除。
        if (card.fromAccount) return
        _ui.update {
            val next = if (id in it.selectedPlaylistIds) {
                it.selectedPlaylistIds - id
            } else {
                it.selectedPlaylistIds + id
            }
            it.copy(selectedPlaylistIds = next)
        }
    }

    fun selectAllPlaylists() {
        _ui.update { state ->
            val all = state.playlists.filterNot { it.fromAccount }.map { it.id }.toSet()
            state.copy(selectedPlaylistIds = if (state.selectedPlaylistIds == all) emptySet() else all)
        }
    }

    /** 删除自己添加的歌单；账号歌单即便被选中也跳过。 */
    fun deleteSelectedPlaylists() {
        val deletable = _ui.value.deletableSelected
        if (deletable.isEmpty()) return
        val updated = savedPlaylists.filterNot { it.id in deletable }
        savedPlaylists = updated
        // 备注与排序里的残留项一并清掉：id 被复用时残留项会把位置串到别的歌单上。
        val cleanedAliases = playlistAliases.filterKeys { it.toLongOrNull() !in deletable }
        val cleanedOrder = playlistOrder.filterNot { it in deletable }
        playlistAliases = cleanedAliases
        playlistOrder = cleanedOrder
        viewModelScope.launch {
            preferences.setMusicPlaylists(updated)
            preferences.setMusicPlaylistAliases(cleanedAliases)
            preferences.setMusicPlaylistOrder(cleanedOrder)
        }
        _ui.update { it.copy(selectedPlaylistIds = emptySet(), playlistSelectionMode = false) }
        publishPlaylists()
    }

    fun startRename(card: PlaylistCard) {
        _ui.update { it.copy(renamingPlaylist = card, renameInput = card.alias.orEmpty(), playlistMenuTarget = null) }
    }

    fun onRenameInputChange(value: String) {
        _ui.update { it.copy(renameInput = value) }
    }

    fun cancelRename() {
        _ui.update { it.copy(renamingPlaylist = null, renameInput = "") }
    }

    /**
     * 保存备注名。
     *
     * 只写本地映射，不会调用任何改歌单名的接口——账号歌单属于服务端数据，
     * 本地备注只是「我这边看起来叫什么」。
     */
    fun confirmRename() {
        val card = _ui.value.renamingPlaylist ?: return
        val value = _ui.value.renameInput.trim()
        val updated = playlistAliases.toMutableMap()
        if (value.isEmpty() || value == card.originalName) {
            updated.remove(card.id.toString())
        } else {
            updated[card.id.toString()] = value
        }
        playlistAliases = updated
        viewModelScope.launch { preferences.setMusicPlaylistAliases(updated) }
        _ui.update { it.copy(renamingPlaylist = null, renameInput = "") }
        publishPlaylists()
    }

    /** 拖动排序后写回顺序；只记 id，账号歌单也能调位置。 */
    fun movePlaylist(fromIndex: Int, toIndex: Int) {
        val current = _ui.value.playlists
        if (fromIndex !in current.indices || toIndex !in current.indices) return
        val reordered = current.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }
        playlistOrder = reordered.map { it.id }
        viewModelScope.launch { preferences.setMusicPlaylistOrder(playlistOrder) }
        publishPlaylists()
    }

    private fun publishPlaylists() {
        _ui.update { state ->
            val alias = playlistAliases
            val accountCards = accountCollections.map { collection ->
                PlaylistCard(
                    id = collection.id,
                    name = alias[collection.id.toString()] ?: collection.name,
                    originalName = collection.name,
                    coverUrl = collection.coverUrl,
                    creator = collection.creator,
                    trackCount = collection.trackCount,
                    fromAccount = true,
                    alias = alias[collection.id.toString()],
                )
            }
            // 账号歌单优先展示；自己添加的同一歌单不再重复出现，
            // 否则卡片 key（playlist_<id>）重复会让 LazyGrid 直接崩溃。
            //
            // 但被过滤掉的条目仍然要能删：否则「未登录时手动加了自己账号里的歌单、
            // 之后再登录」会留下一条永远看不见也删不掉的记录。
            val accountIds = accountCards.mapTo(HashSet()) { it.id }
            val savedCards = savedPlaylists
                .filterNot { it.id in accountIds }
                .map { saved ->
                    PlaylistCard(
                        id = saved.id,
                        name = alias[saved.id.toString()] ?: saved.name,
                        originalName = saved.name,
                        coverUrl = saved.coverUrl,
                        creator = saved.creator,
                        trackCount = saved.trackCount,
                        fromAccount = false,
                        alias = alias[saved.id.toString()],
                        isAlbum = saved.isAlbum,
                    )
                }
            val combined = accountCards + savedCards
            // 应用用户拖拽出的顺序；新出现的歌单排在末尾。
            val orderIndex = playlistOrder.withIndex().associate { (index, id) -> id to index }
            val ordered = combined.sortedBy { orderIndex[it.id] ?: Int.MAX_VALUE }
            state.copy(playlists = ordered)
        }
    }

    fun refreshAccountPlaylists() {
        val account = _ui.value.account ?: return
        // 同一时间只保留一次刷新：登录成功与 sessionFlow 会各触发一次，
        // 并发请求同一接口会让 playlistsLoading 与列表状态互相覆盖。
        playlistJob?.cancel()
        _ui.update { it.copy(playlistsLoading = true, playlistError = null) }
        playlistJob = viewModelScope.launch {
            val result = repository.userPlaylists(account.userId)
            // 请求期间可能已经退出登录或换了账号，这时结果必须丢弃。
            if (_ui.value.account?.userId != account.userId) return@launch
            result.fold(
                onSuccess = { collections ->
                    accountCollections = collections
                    _ui.update { it.copy(playlistsLoading = false) }
                    // 不删除本地里与账号歌单同 id 的条目：它们只是被去重隐藏
                    // （publishPlaylists 里 filterNot），退出登录后仍会重新出现。
                    // 直接删会变成「登录一下歌单就没了」的静默数据丢失。
                },
                onFailure = { error ->
                    _ui.update {
                        it.copy(
                            playlistsLoading = false,
                            playlistError = error.message ?: "歌单加载失败",
                        )
                    }
                }
            )
            publishPlaylists()
        }
    }

    // ==================== 登录 ====================

    /** 申请登录二维码；由调用方在协程里 await，避免回调把状态机拆成两段。 */
    suspend fun createQrCode(): Result<NeteaseQrCode> = loginClient.createQrCode()

    /**
     * 轮询扫码状态；成功后写入会话并刷新账号歌单。
     * 重新生成二维码会取消旧任务，避免两个轮询同时改登录态。
     */
    fun startQrPolling(
        key: String,
        onStatus: (NeteaseQrStatus, String) -> Unit,
        onSuccess: (NeteaseAccount) -> Unit,
        onFailure: (String) -> Unit,
    ) {
        qrPollJob?.cancel()
        qrPollJob = viewModelScope.launch {
            while (true) {
                delay(2_000)
                val poll = loginClient.poll(key).getOrElse {
                    onFailure(it.message ?: "二维码状态获取失败")
                    return@launch
                }
                when (poll.status) {
                    NeteaseQrStatus.WAITING -> onStatus(poll.status, "等待扫码")
                    NeteaseQrStatus.SCANNED -> onStatus(poll.status, "已扫码，请在手机上确认")
                    NeteaseQrStatus.EXPIRED -> {
                        onStatus(poll.status, "二维码已过期")
                        return@launch
                    }
                    NeteaseQrStatus.ERROR -> {
                        onFailure(poll.message ?: "登录失败")
                        return@launch
                    }
                    NeteaseQrStatus.SUCCESS -> {
                        val cookie = poll.cookie
                        if (cookie.isNullOrBlank()) {
                            onFailure("登录成功但未拿到凭证")
                            return@launch
                        }
                        val account = loginClient.fetchAccount(cookie).getOrElse {
                            onFailure(it.message ?: "登录状态校验失败")
                            return@launch
                        }
                        _ui.update { it.copy(account = account) }
                        refreshAccountPlaylists()
                        onSuccess(account)
                        return@launch
                    }
                }
            }
        }
    }

    fun cancelQrPolling() {
        qrPollJob?.cancel()
        qrPollJob = null
    }

    fun logout() {
        cancelQrPolling()
        // 在途的歌单请求要在登出后失效，否则它返回时会把账号歌单重新填回来。
        playlistJob?.cancel()
        playlistJob = null
        NeteaseSessionStore.clear()
        accountCollections = emptyList()
        _ui.update { it.copy(account = null, playlistError = null, playlistsLoading = false) }
        publishPlaylists()
    }

    // ==================== 播放 ====================

    fun playTrack(track: MusicTrack, queue: List<MusicTrack> = _ui.value.results) {
        player.play(track, queue)
    }

    fun playCollection(collection: MusicCollection) {
        player.playQueue(collection.tracks)
    }

    fun enqueueSelected() {
        val tracks = _ui.value.selectedTracks().ifEmpty { _ui.value.results }
        player.enqueue(tracks)
    }

    fun playNext(track: MusicTrack) = player.playNext(track)

    // ==================== 选择与下载 ====================

    fun toggleSelect(trackId: Long) {
        _ui.update { state ->
            val next = if (trackId in state.selectedIds) {
                state.selectedIds - trackId
            } else {
                state.selectedIds + trackId
            }
            state.copy(selectedIds = next)
        }
    }

    fun selectAll() {
        _ui.update { state ->
            val all = state.results.map { it.id }.toSet()
            state.copy(selectedIds = if (state.selectedIds == all) emptySet() else all)
        }
    }

    /** 下载选中项；没有选中时下载全部搜索结果。 */
    fun downloadSelected() {
        if (_ui.value.batch.running) return
        val targets = _ui.value.selectedTracks().ifEmpty { _ui.value.results }
        if (targets.isEmpty()) {
            _ui.update { it.copy(error = "没有可下载的歌曲") }
            return
        }
        startBatch(targets)
    }

    fun downloadAll() {
        if (_ui.value.batch.running) return
        val targets = _ui.value.results
        if (targets.isEmpty()) {
            _ui.update { it.copy(error = "没有可下载的歌曲") }
            return
        }
        startBatch(targets)
    }

    fun downloadTrack(track: MusicTrack) {
        if (_ui.value.batch.running) return
        startBatch(listOf(track))
    }

    private fun startBatch(tracks: List<MusicTrack>) {
        // 与播放器保持一致：固定标准档。非会员请求更高档位会被服务端静默降级，
        // 与其给用户一个名不副实的选项，不如不做这个入口。
        val quality = MusicQuality.STANDARD
        _ui.update { it.copy(error = null, batch = MusicBatchProgress(total = tracks.size, running = true)) }
        // 必须先登记再启动前台服务：服务创建时若看到 activeCount == 0 会立刻 stopSelf。
        val sessionKey = "music_batch_${System.currentTimeMillis()}"
        DownloadSessionTracker.begin(sessionKey)
        DownloadForegroundService.start(getApplication())
        downloadJob = viewModelScope.launch {
            var finished = 0
            var failed = 0
            val failures = mutableListOf<String>()
            val warnings = mutableListOf<String>()
            try {
                for (track in tracks) {
                    _ui.update {
                        it.copy(batch = it.batch.copy(currentTitle = track.name, currentFraction = 0f, speedText = ""))
                    }
                    var lastError: String? = null
                    var lastWarning: String? = null
                    val result = downloader.download(track, quality) { progress: MusicDownloadProgress ->
                        if (progress.error != null) lastError = progress.error
                        if (progress.metadataWarning != null) lastWarning = progress.metadataWarning
                        _ui.update {
                            it.copy(
                                batch = it.batch.copy(
                                    currentTitle = track.name,
                                    currentFraction = progress.fraction,
                                    speedText = progress.speedText,
                                )
                            )
                        }
                        // 前台服务展示的是整批进度，而不是单曲进度。
                        DownloadSessionTracker.update(
                            progress = (finished + progress.fraction) / tracks.size.coerceAtLeast(1),
                            speedText = progress.speedText,
                        )
                    }
                    if (result.isSuccess) {
                        finished++
                        // 完成通知用「本首歌」的 key，避免被 finally 里的 session 清理连带撤掉。
                        DownloadNotifier.complete(
                            getApplication(),
                            "music_done_${track.id}_$finished",
                            "已下载《${track.name}》",
                            savedTo = "已保存到 Music/ClipFlow",
                        )
                        _ui.update { it.copy(downloadedIds = it.downloadedIds + track.id) }
                        // 音频落盘成功但标签不全时也要告诉用户，否则「下载了但没封面」无从得知。
                        lastWarning?.let { warnings += "《${track.name}》$it" }
                    } else {
                        failed++
                        val reason = lastError ?: result.exceptionOrNull()?.message
                        if (!reason.isNullOrBlank()) failures += "《${track.name}》$reason"
                    }
                    _ui.update {
                        it.copy(batch = it.batch.copy(finished = finished, failed = failed, currentFraction = 0f))
                    }
                }
            } finally {
                DownloadSessionTracker.finish(sessionKey)
                // 只撤掉「正在下载」那条前台通知；每首歌的完成通知用的是各自的任务 key。
                DownloadNotifier.cancel(getApplication(), sessionKey)
            }
            _ui.update {
                it.copy(
                    batch = it.batch.copy(
                        running = false,
                        currentFraction = 0f,
                        speedText = "",
                        message = buildString {
                            append(if (failed > 0) "完成 $finished 首，失败 $failed 首" else "已完成 $finished 首")
                            if (failures.isNotEmpty()) {
                                append("；")
                                append(failures.take(2).joinToString("；"))
                                if (failures.size > 2) append("；等 ${failures.size} 首")
                            }
                            if (warnings.isNotEmpty()) {
                                append("；")
                                append(warnings.take(2).joinToString("；"))
                                if (warnings.size > 2) append("；等 ${warnings.size} 首")
                            }
                        },
                    )
                )
            }
        }
    }

    fun cancelBatch() {
        downloadJob?.cancel()
        downloadJob = null
        _ui.update { it.copy(batch = it.batch.copy(running = false, speedText = "", message = "已取消")) }
    }

    fun dismissBatchMessage() {
        _ui.update { it.copy(batch = it.batch.copy(message = null)) }
    }

    private fun MusicUiState.selectedTracks(): List<MusicTrack> =
        if (selectedIds.isEmpty()) emptyList() else results.filter { it.id in selectedIds }
}

/** 音乐历史在 history 表里的 platform 标记，与 HistoryViewModel 保持一致。 */
internal const val HISTORY_PLATFORM_MUSIC = "music"

/**
 * 该错误是否表示「这个 id 不是歌单」。
 *
 * 只认接口给出的明确措辞，网络错误、超时、鉴权失败都不算——
 * 那些情况下换接口重试只会多打一次无效请求，还会掩盖真正的原因。
 */
private fun Throwable.isNotFound(): Boolean {
    val message = message.orEmpty()
    return message.contains("不存在") || message.contains("不可见")
}
