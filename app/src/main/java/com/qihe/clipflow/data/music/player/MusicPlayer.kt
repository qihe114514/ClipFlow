package com.qihe.clipflow.data.music.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.qihe.clipflow.data.music.MusicPlatform
import com.qihe.clipflow.data.music.MusicRepository
import com.qihe.clipflow.data.music.MusicTrack
import com.qihe.clipflow.data.music.ResolvedStream
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.lyric.findLineIndexAt
import com.qihe.clipflow.data.music.lyric.LyricRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

enum class RepeatMode { OFF, ALL, ONE }

data class PlayerUiState(
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffle: Boolean = false,
    val error: String? = null,
    val lyric: LyricDocument = LyricDocument.EMPTY,
    val lyricLoading: Boolean = false,
    val activeLineIndex: Int = -1,
    /** 实际解析到的码率（kbps），无法估算时为 null。 */
    val streamBitrateKbps: Int? = null,
) {
    val current: MusicTrack? get() = queue.getOrNull(currentIndex)
    val hasTrack: Boolean get() = current != null
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * 应用内播放器：ExoPlayer 只承载「当前这一首」，播放队列由状态层自己维护。
 *
 * 这样做的原因：ExoPlayer 的播放列表需要预先拿到可用的媒体地址，
 * 而网易云的直链要先经过一次解析，把队列塞进 ExoPlayer 会让每次切歌
 * 都触发一轮并发解析。交由状态层按需 prepare 更可控，也更好做错误提示。
 */
class MusicPlayer(private val context: Context) {

    private val repository = MusicRepository()
    private val lyricRepository = LyricRepository()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var tickerJob: Job? = null
    private var lyricJob: Job? = null
    private var prepareJob: Job? = null

    private val player: ExoPlayer by lazy {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            // 让播放器接管音频焦点：来电/其他应用播放时自动暂停或压低音量。
            setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .build(),
                true,
            )
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.update { it.copy(isPlaying = isPlaying) }
                    if (isPlaying) startTicker() else stopTicker()
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_READY -> _state.update {
                            it.copy(isLoading = false, durationMs = duration.coerceAtLeast(0))
                        }
                        Player.STATE_ENDED -> onTrackEnded()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isPlaying = false,
                            error = "播放失败（${error.errorCodeName}）",
                        )
                    }
                }
            })
        }
    }

    /** 用一首歌开始播放；queue 为空时只播这一首。 */
    fun play(track: MusicTrack, queue: List<MusicTrack> = listOf(track)) {
        val resolvedQueue = queue.ifEmpty { listOf(track) }
        val startIndex = resolvedQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        _state.update {
            it.copy(
                queue = resolvedQueue,
                currentIndex = startIndex,
                isLoading = true,
                error = null,
                positionMs = 0,
                durationMs = track.durationMs,
                activeLineIndex = -1,
                lyric = LyricDocument.EMPTY,
            )
        }
        prepareCurrent(autoplay = true)
    }

    /** 追加到队列末尾，不打断当前播放。 */
    fun enqueue(tracks: List<MusicTrack>) {
        if (tracks.isEmpty()) return
        val current = _state.value
        if (current.queue.isEmpty()) {
            play(tracks.first(), tracks)
            return
        }
        val merged = current.queue + tracks.filterNot { new -> current.queue.any { it.id == new.id } }
        if (merged.size != current.queue.size) {
            _state.update { it.copy(queue = merged) }
        }
    }

    fun togglePlayPause() {
        when {
            // 解析中再点一次 = 取消这次加载（音源解析最长 45 秒，不能只靠等）。
            _state.value.isLoading -> {
                prepareJob?.cancel()
                prepareJob = null
                player.stop()
                player.clearMediaItems()
                _state.update {
                    it.copy(
                        isLoading = false,
                        isPlaying = false,
                        positionMs = 0,
                        activeLineIndex = -1,
                        error = null,
                    )
                }
            }
            player.isPlaying -> player.pause()
            player.playbackState == Player.STATE_ENDED -> {
                // 队列播完后 play() 无效，必须回到开头重新播放。
                player.seekTo(0L)
                player.play()
            }
            player.playbackState == Player.STATE_IDLE -> prepareCurrent(autoplay = true)
            else -> player.play()
        }
    }

    fun next() {
        val state = _state.value
        if (state.queue.isEmpty()) return
        val nextIndex = nextIndexFor(state, step = 1) ?: return
        switchTo(nextIndex)
    }

    fun previous() {
        val state = _state.value
        if (state.queue.isEmpty()) return
        if (player.currentPosition > 3_000L) {
            player.seekTo(0L)
            _state.update { it.copy(positionMs = 0) }
            return
        }
        val prevIndex = nextIndexFor(state, step = -1) ?: 0
        switchTo(prevIndex)
    }

    fun playAt(index: Int) {
        if (_state.value.queue.getOrNull(index) == null) return
        switchTo(index)
    }

    fun seekTo(positionMs: Long) {
        val duration = _state.value.durationMs
        val target = positionMs.coerceIn(0L, if (duration > 0) duration else positionMs)
        player.seekTo(target)
        _state.update {
            it.copy(positionMs = target, activeLineIndex = it.lyric.findLineIndexAt(target))
        }
    }

    fun seekToFraction(fraction: Float) {
        val duration = _state.value.durationMs
        if (duration > 0) seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
    }

    fun setRepeatMode(mode: RepeatMode) {
        _state.update { it.copy(repeatMode = mode) }
    }

    fun cycleRepeatMode() {
        setRepeatMode(
            when (_state.value.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
        )
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffle = !it.shuffle) }
    }


    fun release() {
        stopTicker()
        lyricJob?.cancel()
        prepareJob?.cancel()
        player.release()
    }

    // ==================== 内部 ====================

    private fun nextIndexFor(state: PlayerUiState, step: Int): Int? {
        val size = state.queue.size
        if (size == 0) return null
        if (state.shuffle && step > 0 && size > 1) {
            return (state.queue.indices - state.currentIndex).randomOrNull()
        }
        val raw = state.currentIndex + step
        return when {
            raw in 0 until size -> raw
            // 手动切歌时单曲循环也应能跳到下一首，否则「下一首」按钮在末曲会失效；
            // 自动播放结束时的单曲循环由 onTrackEnded 单独处理。
            state.repeatMode != RepeatMode.OFF -> (raw + size) % size
            else -> null
        }
    }

    private fun switchTo(index: Int) {
        val track = _state.value.queue.getOrNull(index) ?: return
        _state.update {
            it.copy(
                currentIndex = index,
                isLoading = true,
                error = null,
                positionMs = 0,
                durationMs = track.durationMs,
                activeLineIndex = -1,
                lyric = LyricDocument.EMPTY,
            )
        }
        prepareCurrent(autoplay = true)
    }

    private fun prepareCurrent(autoplay: Boolean) {
        val track = _state.value.current ?: return
        prepareJob?.cancel()
        lyricJob?.cancel()
        // 切歌/换源期间先停掉旧音频：否则解析失败时上一首会顶着新标题继续播。
        player.stop()
        player.clearMediaItems()
        // 码率属于上一首的信息，换曲时必须清掉，否则头部会显示旧值。
        _state.update {
            it.copy(isLoading = true, error = null, isPlaying = false, streamBitrateKbps = null)
        }

        prepareJob = scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                when {
                    track.audioUrl.isNotBlank() ->
                        Result.success(ResolvedStream(url = track.audioUrl))
                    // QQ 音乐的 id 是本地哈希，绝不能拿去查网易云接口，
                    // 否则会播到一首完全无关的歌。上游暂不可用时明确报错。
                    track.platform != MusicPlatform.NETEASE ->
                        Result.failure(IOException("QQ 音乐播放暂不可用，请使用网易云曲目"))
                    else -> repository.songUrls(track.id).fold(
                        onSuccess = { urls ->
                            repository.resolveStreamUrl(urls.first().url.orEmpty())
                        },
                        onFailure = { Result.failure(it) },
                    )
                }
            }
            // 解析期间用户可能已经切歌。
            if (_state.value.current?.stableKey != track.stableKey) return@launch

            resolved.fold(
                onSuccess = { stream ->
                    player.setMediaItem(track.toMediaItem(stream.url))
                    player.prepare()
                    if (autoplay) player.play()
                    _state.update {
                        it.copy(
                            isLoading = false,
                            // 该接口只提供标准音质，按实际字节标注，不虚构无损。
                            streamBitrateKbps = stream.estimatedBitrateKbps(track.durationMs),
                        )
                    }
                    loadLyric(track)
                },
                onFailure = { error ->
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isPlaying = false,
                            positionMs = 0,
                            durationMs = 0,
                            activeLineIndex = -1,
                            error = error.message ?: "无法播放这首歌",
                        )
                    }
                }
            )
        }
    }

    private fun loadLyric(track: MusicTrack) {
        lyricJob?.cancel()
        _state.update { it.copy(lyricLoading = true, lyric = LyricDocument.EMPTY, activeLineIndex = -1) }
        // 歌词同样只能查网易云；QQ 曲目的 id 无意义，不查。
        if (track.platform != MusicPlatform.NETEASE) {
            _state.update { it.copy(lyricLoading = false) }
            return
        }
        lyricJob = scope.launch {
            val lyric = withContext(Dispatchers.IO) {
                val netease = repository.lyric(track.id).getOrNull()
                lyricRepository.load(
                    songId = track.id,
                    neteaseLrc = netease?.lrc,
                    neteaseTranslation = netease?.tlyric,
                    neteaseRoman = netease?.romalrc,
                    neteaseWordLevel = netease?.klyric,
                )
            }
            if (_state.value.current?.id != track.id) return@launch
            _state.update {
                it.copy(
                    lyric = lyric,
                    lyricLoading = false,
                    activeLineIndex = lyric.findLineIndexAt(it.positionMs),
                )
            }
        }
    }

    private fun onTrackEnded() {
        val state = _state.value
        when {
            state.repeatMode == RepeatMode.ONE -> {
                player.seekTo(0L)
                player.play()
            }
            else -> {
                val next = nextIndexFor(state, step = 1)
                if (next != null) {
                    switchTo(next)
                } else {
                    _state.update { it.copy(isPlaying = false, positionMs = state.durationMs) }
                }
            }
        }
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (true) {
                val position = player.currentPosition.coerceAtLeast(0L)
                _state.update { state ->
                    state.copy(
                        positionMs = position,
                        durationMs = player.duration.takeIf { it > 0 } ?: state.durationMs,
                        activeLineIndex = state.lyric.findLineIndexAt(position),
                    )
                }
                delay(60)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }
}

private fun MusicTrack.toMediaItem(url: String): MediaItem =
    MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(url)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(name)
                .setArtist(artists)
                .setAlbumTitle(album)
                .setArtworkUri(coverUrl.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) })
                .build()
        )
        .build()

/** 全局单例：底部迷你条与全屏播放器共享同一份播放状态。 */
object MusicPlayerHolder {
    @Volatile
    private var instance: MusicPlayer? = null

    fun get(context: Context): MusicPlayer =
        instance ?: synchronized(this) {
            instance ?: MusicPlayer(context.applicationContext).also { instance = it }
        }
}
