package com.qihe.clipflow.ui.music

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.qihe.clipflow.data.music.MusicCollection
import com.qihe.clipflow.data.music.MusicLink
import com.qihe.clipflow.data.music.MusicLinkParser
import com.qihe.clipflow.data.music.MusicQuality
import com.qihe.clipflow.data.music.MusicRepository
import com.qihe.clipflow.data.music.MusicTrack
import com.qihe.clipflow.data.music.QqMusicLinkParser
import com.qihe.clipflow.data.music.QqMusicRepository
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

data class MusicUiState(
    val input: String = "",
    val searching: Boolean = false,
    val results: List<MusicTrack> = emptyList(),
    val collection: MusicCollection? = null,
    val error: String? = null,
    val selectedIds: Set<Long> = emptySet(),
    val quality: MusicQuality = MusicQuality.STANDARD,
    val batch: MusicBatchProgress = MusicBatchProgress(),
    /** 已成功下载过的歌曲 id，用于列表上打勾。 */
    val downloadedIds: Set<Long> = emptySet(),
) {
    val hasSelection: Boolean get() = selectedIds.isNotEmpty()
}

class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MusicRepository()
    private val qqRepository = QqMusicRepository()
    private val downloader = MusicDownloader(application)
    private val player: MusicPlayer = MusicPlayerHolder.get(application)

    val playerState: StateFlow<PlayerUiState> = player.state

    private val _ui = MutableStateFlow(MusicUiState())
    val uiState: StateFlow<MusicUiState> = _ui

    private var searchJob: Job? = null
    private var downloadJob: Job? = null

    val musicPlayer: MusicPlayer get() = player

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
                // 取消请求后必须手动复位：被取消的协程不会走到 onFailure，
                // 否则按钮会永远停在「解析中」。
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
     * 主入口：输入可能是歌曲/歌单/专辑链接，也可能是搜索关键词。
     * 链接优先按类型直接取数据，纯文本按关键词搜索。
     */
    fun submit() {
        val input = _ui.value.input.trim()
        if (input.isEmpty()) {
            _ui.update { it.copy(error = "请输入歌名、歌手，或粘贴网易云 / QQ 音乐链接") }
            return
        }
        when (val link = MusicLinkParser.parse(input)) {
            is MusicLink.Song -> loadSongById(link.id)
            is MusicLink.Playlist -> loadPlaylist(link.id)
            is MusicLink.Album -> loadAlbum(link.id)
            is MusicLink.QqSong -> loadQqSong(link.mid)
            is MusicLink.QqPlaylist, is MusicLink.QqAlbum -> _ui.update {
                it.copy(error = "QQ 音乐歌单 / 专辑暂不支持，请改用网易云歌单")
            }
            null -> {
                when {
                    MusicLinkParser.isShortLink(input) -> resolveShortLinkAndLoad(input)
                    // QQ 音乐的 c6.y.qq.com 分享短链：跟随重定向后按真实链接再判一次。
                    QqMusicLinkParser.isShortLink(input) -> resolveQqShortLink(input)
                    QqMusicLinkParser.looksLikeQqMusic(input) -> _ui.update {
                        it.copy(error = "无法识别这条 QQ 音乐链接，请打开单曲页面后复制链接")
                    }
                    else -> search(input)
                }
            }
        }
    }

    /** QQ 音乐分享短链（c6.y.qq.com）→ 跟随重定向后重新走 submit。 */
    private fun resolveQqShortLink(input: String) {
        searchJob?.cancel()
        _ui.update { it.copy(searching = true, error = null, selectedIds = emptySet(), results = emptyList(), collection = null) }
        searchJob = viewModelScope.launch {
            val raw = QqMusicLinkParser.shortLinkUrl(input) ?: input
            val resolved = withContext(Dispatchers.IO) {
                com.qihe.clipflow.data.music.MusicApiClient.resolveShortLink(raw)
            }
            val link = MusicLinkParser.parse(resolved)
            if (link == null) {
                _ui.update { it.copy(searching = false, error = "无法解析这个 QQ 音乐短链") }
                return@launch
            }
            _ui.update { it.copy(searching = false) }
            when (link) {
                is MusicLink.QqSong -> loadQqSong(link.mid)
                is MusicLink.Song -> loadSongById(link.id)
                is MusicLink.Playlist -> loadPlaylist(link.id)
                is MusicLink.Album -> loadAlbum(link.id)
                is MusicLink.QqPlaylist, is MusicLink.QqAlbum -> _ui.update {
                    it.copy(error = "QQ 音乐歌单 / 专辑暂不支持，请改用网易云歌单")
                }
            }
        }
    }

    /** QQ 音乐单曲：上游接口不稳定，失败时说明是平台侧问题。 */
    private fun loadQqSong(mid: String) {
        searchJob?.cancel()
        _ui.update {
            it.copy(
                searching = true,
                error = null,
                selectedIds = emptySet(),
                // 新请求开始时清掉旧列表，否则加载期间会显示上一批结果并可被批量下载。
                results = emptyList(),
                collection = null,
            )
        }
        searchJob = viewModelScope.launch {
            qqRepository.songDetail(mid).fold(
                onSuccess = { track ->
                    _ui.update {
                        it.copy(searching = false, results = listOf(track), collection = null)
                    }
                },
                onFailure = { error ->
                    _ui.update {
                        it.copy(searching = false, error = error.message ?: "QQ 音乐解析失败")
                    }
                }
            )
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
                // 换一批结果必须清空选择，否则「已选 N / M」会混入上一批的 id。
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
            it.copy(
                searching = true,
                error = null,
                selectedIds = emptySet(),
                // 新请求开始时清掉旧列表，否则加载期间会显示上一批结果并可被批量下载。
                results = emptyList(),
                collection = null,
            )
        }
        searchJob = viewModelScope.launch {
            repository.songDetail(songId).fold(
                onSuccess = { track ->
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
            it.copy(
                searching = true,
                error = null,
                selectedIds = emptySet(),
                // 新请求开始时清掉旧列表，否则加载期间会显示上一批结果并可被批量下载。
                results = emptyList(),
                collection = null,
            )
        }
        searchJob = viewModelScope.launch {
            repository.playlist(playlistId).fold(
                onSuccess = { collection ->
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
            it.copy(
                searching = true,
                error = null,
                selectedIds = emptySet(),
                // 新请求开始时清掉旧列表，否则加载期间会显示上一批结果并可被批量下载。
                results = emptyList(),
                collection = null,
            )
        }
        searchJob = viewModelScope.launch {
            repository.album(albumId).fold(
                onSuccess = { collection ->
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
     * 网易云 163cn.tv 分享短链：先跟随重定向再按真实链接处理。
     *
     * 这里不用 `loadSongById` 之类的入口——它们第一件事就是 cancel searchJob，
     * 会把正在执行的自己取消掉。改为在同一个协程里走完整条链路。
     */
    private fun resolveShortLinkAndLoad(input: String) {
        searchJob?.cancel()
        _ui.update {
            it.copy(
                searching = true,
                error = null,
                selectedIds = emptySet(),
                // 新请求开始时清掉旧列表，否则加载期间会显示上一批结果并可被批量下载。
                results = emptyList(),
                collection = null,
            )
        }
        searchJob = viewModelScope.launch {
            val raw = MusicLinkParser.shortLinkUrl(input) ?: input
            val resolved = withContext(Dispatchers.IO) {
                com.qihe.clipflow.data.music.MusicApiClient.resolveShortLink(raw)
            }
            val link = MusicLinkParser.parse(resolved)
            if (link == null) {
                _ui.update { it.copy(searching = false, error = "无法解析这个网易云短链") }
                return@launch
            }
            val loaded = when (link) {
                is MusicLink.Song -> repository.songDetail(link.id).map { listOf(it) to null }
                is MusicLink.Playlist -> repository.playlist(link.id).map { it.tracks to it }
                is MusicLink.Album -> repository.album(link.id).map { it.tracks to it }
                // 短链只可能来自网易云分享页。
                is MusicLink.QqSong, is MusicLink.QqPlaylist, is MusicLink.QqAlbum ->
                    Result.failure(IllegalStateException("无法解析这个短链"))
            }
            loaded.fold(
                onSuccess = { (tracks, collection) ->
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

    // ==================== 播放 ====================

    fun playTrack(track: MusicTrack, queue: List<MusicTrack> = _ui.value.results) {
        player.play(track, queue)
    }

    fun enqueueAll() {
        val tracks = _ui.value.selectedTracks().ifEmpty { _ui.value.results }
        player.enqueue(tracks)
    }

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

    fun setQuality(quality: MusicQuality) {
        _ui.update { it.copy(quality = quality) }
    }

    /** 下载选中项；没有选中时下载全部搜索结果（便于“一键下载整张歌单”）。 */
    fun downloadSelected() {
        if (_ui.value.batch.running) return
        val targets = _ui.value.selectedTracks().ifEmpty { _ui.value.results }
        if (targets.isEmpty()) {
            _ui.update { it.copy(error = "没有可下载的歌曲") }
            return
        }
        startBatch(targets)
    }

    /** 下载整个列表（歌单 / 专辑的「下载全部」）。 */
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
        val quality = _ui.value.quality
        _ui.update {
            it.copy(
                error = null,
                batch = MusicBatchProgress(total = tracks.size, running = true),
            )
        }
        // 必须先登记再启动前台服务：服务创建时若看到 activeCount == 0 会立刻 stopSelf。
        val sessionKey = "music_batch_${System.currentTimeMillis()}"
        DownloadSessionTracker.begin(sessionKey)
        DownloadForegroundService.start(getApplication())
        downloadJob = viewModelScope.launch {
            var finished = 0
            var failed = 0
            val warnings = mutableListOf<String>()
            val failures = mutableListOf<String>()
            try {
                for (track in tracks) {
                    _ui.update {
                        it.copy(
                            batch = it.batch.copy(
                                currentTitle = track.name,
                                currentFraction = 0f,
                                speedText = "",
                            )
                        )
                    }
                    val warning = StringBuilder()
                    var lastError: String? = null
                    val result = downloader.download(track, quality) { progress: MusicDownloadProgress ->
                        if (progress.metadataWarning != null) {
                            warning.setLength(0)
                            warning.append(progress.metadataWarning)
                        }
                        if (progress.error != null) lastError = progress.error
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
                        if (warning.isNotEmpty()) warnings += "《${track.name}》${warning}"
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
                        // 把真实原因带回总结里：版权限制、QQ 不可用、保存失败各不相同。
                        val reason = lastError ?: result.exceptionOrNull()?.message
                        if (!reason.isNullOrBlank()) {
                            failures += "《${track.name}》$reason"
                        }
                    }
                    _ui.update {
                        it.copy(
                            batch = it.batch.copy(finished = finished, failed = failed, currentFraction = 0f)
                        )
                    }
                }
            } finally {
                DownloadSessionTracker.finish(sessionKey)
                // 只撤掉「正在下载」那条前台通知；每首歌的完成通知用的是各自的任务 key，
                // 在这里取消 sessionKey 会把刚弹出的完成通知一起抹掉。
                DownloadNotifier.cancel(getApplication(), sessionKey)
            }
            _ui.update {
                it.copy(
                    batch = it.batch.copy(
                        running = false,
                        currentFraction = 0f,
                        speedText = "",
                        message = buildString {
                            // 有封装失败时不能先说「已封装」，否则同一句里自相矛盾。
                            if (failed > 0) {
                                append("完成 $finished 首，失败 $failed 首")
                            } else if (warnings.isEmpty()) {
                                append("已完成 $finished 首，已封装封面与歌词")
                            } else {
                                append("已完成 $finished 首")
                            }
                            // 先给失败的真实原因（版权限制 / QQ 不可用 / 保存失败各不相同）。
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
        _ui.update {
            it.copy(batch = it.batch.copy(running = false, speedText = "", message = "已取消"))
        }
    }

    fun dismissBatchMessage() {
        _ui.update { it.copy(batch = it.batch.copy(message = null)) }
    }

    private fun MusicUiState.selectedTracks(): List<MusicTrack> =
        if (selectedIds.isEmpty()) emptyList() else results.filter { it.id in selectedIds }
}
