package com.qihe.clipflow.data.music.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.qihe.clipflow.data.music.MusicQuality
import com.qihe.clipflow.data.music.MusicRepository
import com.qihe.clipflow.data.music.MusicTrack
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.lyric.LyricRepository
import com.qihe.clipflow.data.music.lyric.findLineIndexAt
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

enum class RepeatMode { OFF, ALL, ONE }

data class PlayerUiState(
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val activeLineIndex: Int = -1,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffle: Boolean = false,
    val error: String? = null,
    val lyric: LyricDocument = LyricDocument.EMPTY,
    val lyricLoading: Boolean = false,
    /** 实际解析到的码率（kbps），无法估算时为 null。 */
    val streamBitrateKbps: Int? = null,
    /** 随机播放的历史，用于「上一首」回到真正播过的那首。 */
    val shuffleHistory: List<Int> = emptyList(),
) {
    val current: MusicTrack? get() = queue.getOrNull(currentIndex)
    val hasTrack: Boolean get() = current != null
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/**
 * 应用内播放器。
 *
 * ExoPlayer 只承载「当前这一首」，播放队列由状态层自己维护：网易云直链要先解析，
 * 把整条队列塞进 ExoPlayer 会让每次切歌都触发并发解析，也不便于给出准确的错误提示。
 *
 * 媒体通知 / 锁屏 / 蓝牙耳机控制由 [MusicPlaybackService] 的 MediaSession 接出去，
 * 它的下一首、上一首通过 [sessionPlayer] 转发回这里，因此队列语义只有一份。
 */
class MusicPlayer(private val context: Context) {

    private val repository = MusicRepository()
    private val lyricRepository = LyricRepository()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()
    private val _playbackPosition = MutableStateFlow(0L)
    val playbackPosition: StateFlow<Long> = _playbackPosition.asStateFlow()

    private fun publishPosition(positionMs: Long) {
        _playbackPosition.value = positionMs.coerceAtLeast(0L)
    }

    private var tickerJob: Job? = null
    private var lyricJob: Job? = null
    private var prepareJob: Job? = null

    /**
     * 请求音质。
     *
     * 目前固定为标准档：非会员请求更高档位时服务端会静默降级，
     * 与其给用户一个「选了无损但仍拿到 128K」的开关，不如不做这个入口。
     * 界面展示的是解析到的实际码率（[PlayerUiState.streamBitrateKbps]），
     * 不虚构音质。
     */
    private val quality: MusicQuality = MusicQuality.STANDARD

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
                    publishPosition(player.currentPosition)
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

    /**
     * 交给 MediaSession 的播放器代理。
     *
     * ExoPlayer 里始终只有一首歌，所以它自己的「下一首」永远是无效命令。
     * 这里把这些命令改道到本类的队列逻辑，通知栏与耳机线控才能正确切歌。
     *
     * 用自定义 getter + backing field 保持**首次访问时才创建**：
     * Media3 的 `@UnstableApi` 是调用级 opt-in，不能直接标在 `by lazy` 委托上；
     * 若改成构造期初始化字段，会连带提前创建 ExoPlayer。
     */
    @get:androidx.media3.common.util.UnstableApi
    internal val sessionPlayer: Player
        get() {
            queueForwardingPlayer?.let { return it }
            return QueueForwardingPlayer(player, this).also { queueForwardingPlayer = it }
        }

    private var queueForwardingPlayer: Player? = null

    // ==================== 队列 ====================

    /** 用一首歌开始播放；queue 为空时只播这一首。 */
    fun play(track: MusicTrack, queue: List<MusicTrack> = listOf(track)) {
        val resolvedQueue = queue.ifEmpty { listOf(track) }
        val startIndex = resolvedQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        publishPosition(0L)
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
                shuffleHistory = emptyList(),
            )
        }
        prepareCurrent(autoplay = true)
        ensurePlaybackService()
    }

    /** 用整张歌单替换队列并从指定曲目开始。 */
    fun playQueue(tracks: List<MusicTrack>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val index = startIndex.coerceIn(0, tracks.lastIndex)
        publishPosition(0L)
        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = index,
                isLoading = true,
                error = null,
                positionMs = 0,
                durationMs = tracks[index].durationMs,
                activeLineIndex = -1,
                lyric = LyricDocument.EMPTY,
                shuffleHistory = emptyList(),
            )
        }
        prepareCurrent(autoplay = true)
        ensurePlaybackService()
    }

    /** 追加到队列末尾，不打断当前播放。 */
    fun enqueue(tracks: List<MusicTrack>) {
        if (tracks.isEmpty()) return
        val current = _state.value
        if (current.queue.isEmpty()) {
            playQueue(tracks)
            return
        }
        val merged = current.queue + tracks.filterNot { new -> current.queue.any { it.id == new.id } }
        if (merged.size != current.queue.size) {
            _state.update { it.copy(queue = merged) }
        }
    }

    /** 插入到「下一首」的位置。 */
    fun playNext(track: MusicTrack) {
        val current = _state.value
        if (current.queue.isEmpty()) {
            play(track)
            return
        }
        val without = current.queue.filterNot { it.id == track.id }
        val anchor = without.indexOfFirst { it.id == current.current?.id }
        val merged = without.toMutableList().apply {
            add((anchor + 1).coerceIn(0, size), track)
        }
        val newIndex = merged.indexOfFirst { it.id == current.current?.id }.coerceAtLeast(0)
        _state.update { it.copy(queue = merged, currentIndex = newIndex) }
    }

    /** 从队列移除；移除的是当前曲目时自动切到下一首。 */
    fun removeAt(index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        val removedCurrent = index == current.currentIndex
        val queue = current.queue.toMutableList().apply { removeAt(index) }
        if (queue.isEmpty()) {
            stop()
            return
        }
        val newIndex = when {
            index < current.currentIndex -> current.currentIndex - 1
            removedCurrent -> current.currentIndex.coerceAtMost(queue.lastIndex)
            else -> current.currentIndex
        }
        // 随机历史存的是索引，移除一项后后面的索引整体前移一位，
        // 不重映射就会让「上一首」跳到错误的曲目。
        val remappedHistory = current.shuffleHistory
            .filter { it != index }
            .map { if (it > index) it - 1 else it }
        _state.update {
            it.copy(queue = queue, currentIndex = newIndex, shuffleHistory = remappedHistory)
        }
        if (removedCurrent) prepareCurrent(autoplay = true)
    }

    /** 清空后续曲目，保留当前播放。 */
    fun clearUpcoming() {
        val keep = _state.value.currentIndex + 1
        if (keep <= 0) return
        _state.update { it.copy(queue = it.queue.take(keep)) }
    }

    // ==================== 播放控制 ====================

    fun togglePlayPause() {
        when {
            // 解析中再点一次 = 取消这次加载（音源解析可能等很久）。
            _state.value.isLoading -> {
                prepareJob?.cancel()
                prepareJob = null
                // 歌词是并行拉取的，取消音源时必须一起取消，
                // 否则它稍后还会把歌词写进状态，而播放器已经是空的了。
                lyricJob?.cancel()
                lyricJob = null
                player.stop()
                player.clearMediaItems()
                publishPosition(0L)
                _state.update {
                    it.copy(
                        isLoading = false,
                        isPlaying = false,
                        lyricLoading = false,
                        positionMs = 0,
                        activeLineIndex = -1,
                        error = null,
                    )
                }
            }
            player.isPlaying -> player.pause()
            player.playbackState == Player.STATE_ENDED -> {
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
            publishPosition(0L)
            _state.update { it.copy(positionMs = 0) }
            return
        }
        val prevIndex = previousIndexFor(state)
        if (prevIndex == null) {
            player.seekTo(0L)
            publishPosition(0L)
            _state.update { it.copy(positionMs = 0) }
            return
        }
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
        publishPosition(target)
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
        _state.update { it.copy(shuffle = !it.shuffle, shuffleHistory = emptyList()) }
    }

    fun stop() {
        prepareJob?.cancel()
        prepareJob = null
        lyricJob?.cancel()
        stopTicker()
        player.stop()
        player.clearMediaItems()
        _state.update { PlayerUiState(repeatMode = it.repeatMode, shuffle = it.shuffle) }
    }

    fun release() {
        stopTicker()
        lyricJob?.cancel()
        prepareJob?.cancel()
        player.release()
    }

    // ==================== 内部 ====================

    /** 是否存在「下一首」：随机模式下只要队列不止一首就成立。 */
    internal fun hasNext(): Boolean {
        val state = _state.value
        if (state.queue.size > 1 && state.shuffle) return true
        return state.currentIndex < state.queue.lastIndex || state.repeatMode != RepeatMode.OFF
    }

    /** 是否存在「上一首」。 */
    internal fun hasPrevious(): Boolean {
        val state = _state.value
        if (state.queue.size > 1 && state.shuffle) return true
        return state.currentIndex > 0 || state.repeatMode != RepeatMode.OFF
    }

    /**
     * 播放开始时拉起媒体服务。
     *
     * Media3 的 MediaSessionService 会在播放期间自行升级为前台服务并发布
     * MediaStyle 通知；这里只需要保证服务已经启动、会话已经建立。
     */
    private fun ensurePlaybackService() {
        runCatching { MusicPlaybackService.start(context) }
    }

    /**
     * 随机模式下「下一首」从未播过的曲目里挑，并记录历史；
     * 「上一首」优先回退历史，避免随机模式下前后两首互相弹跳。
     */
    private fun nextIndexFor(state: PlayerUiState, step: Int): Int? {
        val size = state.queue.size
        if (size == 0) return null
        if (state.shuffle && size > 1) {
            val played = state.shuffleHistory.toSet() + state.currentIndex
            val target = state.queue.indices.filterNot { it in played }.randomOrNull()
                ?: (state.queue.indices - state.currentIndex).randomOrNull()
                ?: return null
            _state.update {
                it.copy(shuffleHistory = (it.shuffleHistory + it.currentIndex).takeLast(size))
            }
            return target
        }
        val raw = state.currentIndex + step
        return when {
            raw in 0 until size -> raw
            // 手动切歌时单曲循环也应能跳到下一首，否则「下一首」在末曲会失效；
            // 自动播放结束时的单曲循环由 onTrackEnded 单独处理。
            state.repeatMode != RepeatMode.OFF -> (raw + size) % size
            else -> null
        }
    }

    private fun previousIndexFor(state: PlayerUiState): Int? {
        if (state.shuffle) {
            val history = state.shuffleHistory
            if (history.isNotEmpty()) {
                _state.update { it.copy(shuffleHistory = it.shuffleHistory.dropLast(1)) }
                return history.last()
            }
            return nextIndexFor(state, step = -1)
        }
        val raw = state.currentIndex - 1
        return when {
            raw >= 0 -> raw
            state.repeatMode != RepeatMode.OFF -> state.queue.lastIndex
            else -> null
        }
    }

    private fun switchTo(index: Int) {
        val track = _state.value.queue.getOrNull(index) ?: return
        publishPosition(0L)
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
        // 歌词与音源并行拉取：歌词链路更长（TTML → QQ → 网易云），串行会让首句迟到。
        loadLyric(track)

        prepareJob = scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                repository.resolvePlayable(track, quality)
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
                            streamBitrateKbps = stream.estimatedBitrateKbps(track.durationMs),
                        )
                    }
                },
                onFailure = { error ->
                    publishPosition(0L)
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
        lyricJob = scope.launch {
            val lyric = withContext(Dispatchers.IO) {
                val netease = repository.lyric(track.id).getOrNull()
                lyricRepository.load(
                    LyricRepository.Input(
                        songId = track.id,
                        name = track.name,
                        artists = track.artists,
                        durationMs = track.durationMs,
                        neteaseLrc = netease?.lrc?.lyric,
                        neteaseTranslation = netease?.tlyric?.lyric,
                        neteaseRoman = netease?.romalrc?.lyric,
                        neteaseWordLevel = netease?.klyric?.lyric,
                    )
                )
            }
            if (_state.value.current?.stableKey != track.stableKey) return@launch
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
                publishPosition(0L)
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
                publishPosition(player.currentPosition)
                delay(100)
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
        .setMediaId(stableKey)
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

/**
 * 把 ExoPlayer 的队列命令转发到 [MusicPlayer] 的真实队列。
 *
 * ExoPlayer 里只放了一首歌，因此它原生的 hasNext / seekToNext 永远是「没有下一首」；
 * 通知栏、锁屏、耳机线控都依赖这些命令，必须显式声明为可用并改道。
 */
@androidx.media3.common.util.UnstableApi
private class QueueForwardingPlayer(
    player: Player,
    private val host: MusicPlayer,
) : androidx.media3.common.ForwardingPlayer(player) {

    /**
     * 每次现算而不是构造时快照。
     *
     * ExoPlayer 的可用命令随播放状态变化（准备前没有 SEEK_IN_CURRENT_MEDIA_ITEM），
     * 构造时快照会把进度拖动等命令永久抹掉，锁屏和通知栏就拖不动进度条。
     */
    override fun getAvailableCommands(): Player.Commands {
        val builder = super.getAvailableCommands().buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS)
            .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        // 队列只有一首且不循环时，「上一首/下一首」没有落点，不该声明为可用，
        // 否则通知栏按钮可点但点了没反应。
        //
        // 必须把 *_MEDIA_ITEM 变体一并移除：Media3 的会话把后者映射成通知栏的
        // 上一首/下一首按钮，只移除非 MEDIA_ITEM 版本按钮仍然可点。
        if (!host.hasNext()) {
            builder.remove(Player.COMMAND_SEEK_TO_NEXT)
            builder.remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
        if (!host.hasPrevious()) {
            builder.remove(Player.COMMAND_SEEK_TO_PREVIOUS)
            builder.remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }
        return builder.build()
    }

    override fun hasNextMediaItem(): Boolean = host.hasNext()

    override fun hasPreviousMediaItem(): Boolean = host.hasPrevious()

    override fun seekToNext() = host.next()

    override fun seekToNextMediaItem() = host.next()

    override fun seekToPrevious() = host.previous()

    override fun seekToPreviousMediaItem() = host.previous()
}

/** 全局单例：底部迷你条、全屏播放器与媒体通知共享同一份播放状态。 */
object MusicPlayerHolder {
    @Volatile
    private var instance: MusicPlayer? = null

    fun get(context: Context): MusicPlayer =
        instance ?: synchronized(this) {
            instance ?: MusicPlayer(context.applicationContext).also { instance = it }
        }

}
