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
import com.qihe.clipflow.data.music.download.MusicDownloadProgress
import com.qihe.clipflow.data.music.download.MusicDownloader
import com.qihe.clipflow.data.music.player.MusicPlayer
import com.qihe.clipflow.data.music.player.MusicPlayerHolder
import com.qihe.clipflow.data.music.player.PlayerUiState
import com.qihe.clipflow.util.DownloadForegroundService
import com.qihe.clipflow.util.DownloadNotifier
import com.qihe.clipflow.util.DownloadSessionTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
        _ui.update {
            it.copy(input = "", results = emptyList(), collection = null, error = null, selectedIds = emptySet())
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
            _ui.update { it.copy(error = "请输入歌名、歌手，或粘贴网易云链接") }
            return
        }
        val link = MusicLinkParser.parse(input)
        when (link) {
            is MusicLink.Song -> loadSongById(link.id)
            is MusicLink.Playlist -> loadPlaylist(link.id)
            is MusicLink.Album -> loadAlbum(link.id)
            null -> {
                if (MusicLinkParser.isShortLink(input)) {
                    resolveShortLinkAndLoad(input)
                } else {
                    search(input)
                }
            }
        }
    }

    fun search(keyword: String = _ui.value.input.trim()) {
        if (keyword.isBlank()) return
        searchJob?.cancel()
        _ui.update { it.copy(searching = true, error = null, results = emptyList(), collection = null) }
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
        _ui.update { it.copy(searching = true, error = null) }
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
        _ui.update { it.copy(searching = true, error = null) }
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
        _ui.update { it.copy(searching = true, error = null) }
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

    /** 网易云 163cn.tv 分享短链：先跟随重定向再按真实链接处理。 */
    private fun resolveShortLinkAndLoad(input: String) {
        searchJob?.cancel()
        _ui.update { it.copy(searching = true, error = null) }
        searchJob = viewModelScope.launch {
            val raw = MusicLinkParser.shortLinkUrl(input) ?: input
            val resolved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.qihe.clipflow.data.music.MusicApiClient.resolveShortLink(raw)
            }
            val link = MusicLinkParser.parse(resolved)
            if (link == null) {
                _ui.update { it.copy(searching = false, error = "无法解析这个网易云短链") }
                return@launch
            }
            when (link) {
                is MusicLink.Song -> loadSongById(link.id)
                is MusicLink.Playlist -> loadPlaylist(link.id)
                is MusicLink.Album -> loadAlbum(link.id)
            }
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
        DownloadForegroundService.start(getApplication())
        downloadJob = viewModelScope.launch {
            var finished = 0
            var failed = 0
            val sessionKey = "music_batch_${System.currentTimeMillis()}"
            DownloadSessionTracker.begin(sessionKey)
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
                    val result = downloader.download(track, quality) { progress: MusicDownloadProgress ->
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
                        DownloadNotifier.complete(getApplication(), sessionKey, "已下载《${track.name}》")
                        _ui.update { it.copy(downloadedIds = it.downloadedIds + track.id) }
                    } else {
                        failed++
                    }
                    _ui.update {
                        it.copy(
                            batch = it.batch.copy(finished = finished, failed = failed, currentFraction = 0f)
                        )
                    }
                }
            } finally {
                DownloadSessionTracker.finish(sessionKey)
            }
            DownloadNotifier.cancel(getApplication(), sessionKey)
            _ui.update {
                it.copy(
                    batch = it.batch.copy(
                        running = false,
                        currentFraction = 0f,
                        speedText = "",
                        message = if (failed == 0) {
                            "已完成 $finished 首，元数据（封面 / 逐字歌词）已封装"
                        } else {
                            "完成 $finished 首，失败 $failed 首"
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
