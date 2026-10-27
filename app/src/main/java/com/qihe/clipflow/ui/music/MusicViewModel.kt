package com.qihe.clipflow.ui.music

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import com.qihe.clipflow.data.music.download.MusicDownloadProgress
import com.qihe.clipflow.data.music.download.MusicDownloader
import com.qihe.clipflow.data.music.player.MusicPlayer
import com.qihe.clipflow.data.music.player.MusicPlayerHolder
import com.qihe.clipflow.data.music.player.PlayerUiState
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

/** 首页歌单卡片。 */
data class PlaylistCard(
    val collection: MusicCollection,
    val fromAccount: Boolean,
)

data class MusicUiState(
    val input: String = "",
    val searching: Boolean = false,
    val results: List<MusicTrack> = emptyList(),
    val collection: MusicCollection? = null,
    val error: String? = null,
    val selectedIds: Set<Long> = emptySet(),
    val batch: MusicBatchProgress = MusicBatchProgress(),
    /** 已成功下载过的歌曲 id，用于列表上打勾。 */
    val downloadedIds: Set<Long> = emptySet(),
    /** 账号歌单 + 手动添加的歌单。 */
    val playlists: List<PlaylistCard> = emptyList(),
    val playlistsLoading: Boolean = false,
    val account: NeteaseAccount? = null,
    /** 账号歌单加载失败原因（不影响手动添加的歌单）。 */
    val playlistError: String? = null,
    /** 是否展开添加歌单的输入面板。 */
    val inputVisible: Boolean = false,
) {
    val hasSelection: Boolean get() = selectedIds.isNotEmpty()
    val isLoggedIn: Boolean get() = account != null
}

class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MusicRepository()
    private val loginClient = NeteaseLoginClient()
    private val downloader = MusicDownloader(application)
    private val historyRepository = com.qihe.clipflow.data.repository.HistoryRepository(
        com.qihe.clipflow.data.local.AppDatabase.getInstance(application).historyDao()
    )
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

    /** 手动添加的歌单/专辑（不随账号刷新丢失）。 */
    private val manualCollections = linkedMapOf<Long, MusicCollection>()
    private var accountCollections: List<MusicCollection> = emptyList()

    init {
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

    /**
     * 音乐解析历史与视频历史共用 history 表，用 platform = "music" 区分，
     * 历史页据此分成两个分栏。
     *
     * 记录的是「用户解析过的内容」（歌单 / 专辑 / 单曲），不是播放流水：
     * 这样历史页里每一条都能点回去重新打开同一个歌单。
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

    // ==================== 输入 ====================

    fun onInputChange(value: String) {
        _ui.update { it.copy(input = value, error = null) }
    }

    fun showInput(visible: Boolean) {
        _ui.update { it.copy(inputVisible = visible, error = null) }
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
     * 输入可能是歌曲/歌单/专辑链接，也可能是搜索关键词。
     * 链接按类型直接取数据，纯文本按关键词搜索。
     */
    fun submit() {
        val input = _ui.value.input.trim()
        if (input.isEmpty()) return
        when (val link = MusicLinkParser.parse(input)) {
            is MusicLink.Song -> loadSongById(link.id)
            is MusicLink.Playlist -> loadPlaylist(link.id)
            is MusicLink.Album -> loadAlbum(link.id)
            null -> {
                if (MusicLinkParser.isShortLink(input)) resolveShortLinkAndLoad(input)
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

    private fun loadPlaylist(playlistId: Long) {
        searchJob?.cancel()
        _ui.update {
            it.copy(searching = true, error = null, selectedIds = emptySet(), results = emptyList(), collection = null)
        }
        searchJob = viewModelScope.launch {
            repository.playlist(playlistId).fold(
                onSuccess = { collection ->
                    rememberManualCollection(collection)
                    saveCollectionHistory(collection)
                    _ui.update {
                        it.copy(
                            searching = false,
                            collection = collection,
                            results = collection.tracks,
                            error = if (collection.tracks.isEmpty()) "这个歌单没有可播放的歌曲" else null,
                        )
                    }
                },
                onFailure = { error ->
                    _ui.update { it.copy(searching = false, error = error.message ?: "加载歌单失败") }
                }
            )
        }
    }

    private fun loadAlbum(albumId: Long) {
        searchJob?.cancel()
        _ui.update {
            it.copy(searching = true, error = null, selectedIds = emptySet(), results = emptyList(), collection = null)
        }
        searchJob = viewModelScope.launch {
            repository.album(albumId).fold(
                onSuccess = { collection ->
                    rememberManualCollection(collection)
                    saveCollectionHistory(collection)
                    _ui.update {
                        it.copy(
                            searching = false,
                            collection = collection,
                            results = collection.tracks,
                            error = if (collection.tracks.isEmpty()) "这个专辑没有可播放的歌曲" else null,
                        )
                    }
                },
                onFailure = { error ->
                    _ui.update { it.copy(searching = false, error = error.message ?: "加载专辑失败") }
                }
            )
        }
    }

    /**
     * 163cn.tv 分享短链：跟随重定向后再按真实链接处理。
     *
     * 不能复用 loadXxx 系列入口——它们第一步就 cancel(searchJob)，
     * 会把正在执行的自己取消掉。
     */
    private fun resolveShortLinkAndLoad(input: String) {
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
                    collection?.let {
                        rememberManualCollection(it)
                        saveCollectionHistory(it)
                    }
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

    /** 打开首页卡片里的歌单（卡片只有元数据，曲目要现拉）。 */
    fun openCollection(card: PlaylistCard) {
        searchJob?.cancel()
        _ui.update {
            it.copy(
                searching = true,
                error = null,
                selectedIds = emptySet(),
                results = emptyList(),
                collection = card.collection,
                inputVisible = false,
            )
        }
        searchJob = viewModelScope.launch {
            repository.playlist(card.collection.id).fold(
                onSuccess = { loaded ->
                    saveCollectionHistory(loaded)
                    _ui.update {
                        it.copy(
                            searching = false,
                            collection = loaded,
                            results = loaded.tracks,
                            error = if (loaded.tracks.isEmpty()) "这个歌单没有可播放的歌曲" else null,
                        )
                    }
                },
                onFailure = { error ->
                    _ui.update { it.copy(searching = false, error = error.message ?: "加载歌单失败") }
                }
            )
        }
    }

    fun closeCollection() {
        _ui.update { it.copy(collection = null, results = emptyList(), selectedIds = emptySet(), error = null) }
    }

    // ==================== 歌单列表 ====================

    private fun rememberManualCollection(collection: MusicCollection) {
        // 账号歌单由 refreshAccountPlaylists 统一管理，这里只记用户手动添加的。
        if (accountCollections.any { it.id == collection.id }) return
        manualCollections[collection.id] = collection.copy(tracks = emptyList())
        publishPlaylists()
    }

    private fun publishPlaylists() {
        _ui.update { state ->
            // 账号歌单优先。手动添加的同一歌单必须过滤掉：
            // 退出登录后手动加过自己的歌单、再登录时它会同时出现在两个来源里，
            // 而卡片 key 是 playlist_<id>，重复 key 会让 LazyGrid 直接抛异常崩溃。
            val accountIds = accountCollections.mapTo(HashSet()) { it.id }
            val manual = manualCollections.values.filterNot { it.id in accountIds }
            state.copy(
                playlists = accountCollections.map { PlaylistCard(it, fromAccount = true) } +
                    manual.map { PlaylistCard(it, fromAccount = false) },
            )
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
                            "music_done_${track.id}_${finished}",
                            "已下载《${track.name}》",
                            savedTo = "已保存到 Music/ClipFlow",
                        )
                        _ui.update { it.copy(downloadedIds = it.downloadedIds + track.id) }
                    } else {
                        failed++
                        val reason = lastError ?: result.exceptionOrNull()?.message
                        if (!reason.isNullOrBlank()) failures += "《${track.name}》$reason"
                    }
                    // 音频落盘成功但标签不全时也要告诉用户，否则「下载了但没封面」无从得知。
                    lastWarning?.let { warning ->
                        if (result.isSuccess) warnings += "《${track.name}》$warning"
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
