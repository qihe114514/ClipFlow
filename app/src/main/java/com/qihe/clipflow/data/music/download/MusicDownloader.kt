package com.qihe.clipflow.data.music.download

import android.content.Context
import com.qihe.clipflow.data.api.model.ContentType
import com.qihe.clipflow.data.music.MusicPlatform
import com.qihe.clipflow.data.music.MusicQuality
import com.qihe.clipflow.data.music.MusicRepository
import com.qihe.clipflow.data.music.MusicTrack
import com.qihe.clipflow.data.music.ResolvedStream
import com.qihe.clipflow.data.music.lyric.LyricDocument
import com.qihe.clipflow.data.music.lyric.LyricRepository
import com.qihe.clipflow.data.music.lyric.LyricSerializer
import com.qihe.clipflow.data.preferences.AppPreferences
import com.qihe.clipflow.data.preferences.MediaDestinationKind
import com.qihe.clipflow.data.preferences.destinationFlowOf
import com.qihe.clipflow.util.DownloadManager
import com.qihe.clipflow.util.DownloadProgress
import com.qihe.clipflow.util.MediaStoreHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException

/** 单曲下载的阶段，进度条按阶段加权合成。 */
enum class MusicDownloadPhase { PREPARING, AUDIO, LYRIC, COVER, TAGGING, SAVING, DONE }

data class MusicDownloadProgress(
    val track: MusicTrack,
    val phase: MusicDownloadPhase = MusicDownloadPhase.PREPARING,
    val fraction: Float = 0f,
    val speedText: String = "",
    val error: String? = null,
    val savedUri: String? = null,
    /** 元数据封装的部分失败说明（音频本身已成功落盘）。 */
    val metadataWarning: String? = null,
) {
    val isDone: Boolean get() = phase == MusicDownloadPhase.DONE && error == null
    val isFailed: Boolean get() = error != null
}

/**
 * 音乐下载器：解析直链 → 下载音频 → 抓封面与逐字歌词 → 写入 ID3 → 落盘到媒体库。
 *
 * 元数据封装是本功能的核心要求，所以「封面 + 歌词」两个抓取失败不会让整首下载失败，
 * 只是少了对应标签；音频本身失败才算失败。
 */
class MusicDownloader(
    context: Context,
    private val musicRepository: MusicRepository = MusicRepository(),
    private val lyricRepository: LyricRepository = LyricRepository(),
) {
    private val appContext = context.applicationContext
    private val downloadManager = DownloadManager(appContext)
    private val preferences = AppPreferences(appContext)

    /**
     * 下载并封装单曲。
     * @param onProgress 进度回调（已按阶段加权）。
     */
    suspend fun download(
        track: MusicTrack,
        quality: MusicQuality = MusicQuality.STANDARD,
        onProgress: (MusicDownloadProgress) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        var current = MusicDownloadProgress(track = track)
        fun emit(update: MusicDownloadProgress) {
            current = update
            onProgress(update)
        }

        try {
            emit(current.copy(phase = MusicDownloadPhase.PREPARING, fraction = 0.02f))

            // QQ 音乐的 id 是本地哈希，不能拿它去查网易云接口，
            // 否则会下载到一首完全无关的歌。上游可用前直接拒绝。
            if (track.platform != MusicPlatform.NETEASE && track.audioUrl.isBlank()) {
                val error = IOException("QQ 音乐下载暂不可用，请使用网易云曲目")
                emit(current.copy(error = error.message))
                return@withContext Result.failure(error)
            }

            // 1) 直链
            val stream = if (track.audioUrl.isNotBlank()) {
                ResolvedStream(url = track.audioUrl)
            } else {
                val urls = musicRepository.songUrls(track.id, quality).getOrElse { error ->
                    emit(current.copy(error = error.message ?: "获取播放链接失败"))
                    return@withContext Result.failure(error)
                }
                musicRepository.resolveStreamUrl(urls.first().url.orEmpty())
                    .getOrElse { error ->
                        emit(current.copy(error = error.message ?: "音源不可用"))
                        return@withContext Result.failure(error)
                    }
            }

            // 2) 音频本体（占总进度 0~70%）
            // 扩展名跟随实际 MIME：把非 MP3 存成 .mp3 会让 ID3 写入失败，也会误导播放器。
            val fileName = safeFileName(track) + AudioFileExtensions.of(stream.mimeType)
            val audioFile = downloadManager.downloadWithProgress(stream.url, fileName, onProgress = { state ->
                if (state.error == null) {
                    emit(
                        current.copy(
                            phase = MusicDownloadPhase.AUDIO,
                            fraction = 0.02f + DownloadProgress.clamp(state.progress) * 0.70f,
                            speedText = state.speedText,
                        )
                    )
                }
            }).getOrElse { error ->
                emit(current.copy(error = error.message ?: "下载失败"))
                return@withContext Result.failure(error)
            }

            // 3) 歌词（逐字优先）+ 封面
            emit(current.copy(phase = MusicDownloadPhase.LYRIC, fraction = 0.75f, speedText = ""))
            val lyricDoc = loadLyric(track)

            emit(current.copy(phase = MusicDownloadPhase.COVER, fraction = 0.82f))
            val coverBytes = downloadCover(track.coverUrl)

            // 4) 封装 ID3
            emit(current.copy(phase = MusicDownloadPhase.TAGGING, fraction = 0.90f))
            val hasLyric = !lyricDoc.isEmpty
            val hasCover = coverBytes != null && coverBytes.isNotEmpty()
            val lrcText = LyricSerializer.toInlineLrc(lyricDoc)
            val tagged = Id3Tagger.write(
                audioFile,
                Id3Tagger.Tag(
                    title = track.name,
                    artist = track.artists,
                    album = track.album,
                    // USLT 写行级 LRC：部分播放器会原样显示 A2 的 <...> 时间标签。
                    lyric = if (hasLyric) LyricSerializer.toLrc(lyricDoc, includeWordTags = false) else "",
                    coverBytes = coverBytes,
                ),
            )

            // 5) 落盘
            emit(current.copy(phase = MusicDownloadPhase.SAVING, fraction = 0.95f))
            val customTree = preferences.destinationFlowOf(MediaDestinationKind.AUDIO).first()
            val outcome = MediaStoreHelper.saveToGallery(
                context = appContext,
                sourceFile = audioFile,
                type = ContentType.AUDIO,
                customTreeUri = customTree,
                title = track.name,
                artist = track.artists,
            )
            if (!outcome.isSuccess) {
                val error = IllegalStateException(outcome.error ?: "保存音频失败")
                emit(current.copy(error = error.message))
                audioFile.delete()
                return@withContext Result.failure(error)
            }

            // 边车 .lrc：系统音乐播放器与第三方播放器都能直接读。
            // 走到这里说明落盘成功，写歌词失败不影响音频本身。
            val sidecarWritten = if (lrcText.isNotBlank()) {
                writeSidecarLyric(track, lrcText, customTree)
            } else {
                false
            }

            audioFile.delete()
            emit(
                current.copy(
                    phase = MusicDownloadPhase.DONE,
                    fraction = 1f,
                    savedUri = outcome.uri.toString(),
                    // 元数据是否真的写进去了要如实报告，不能无条件宣称「已封装」。
                    // 逐项检查：没有歌词 / 没有封面 / 标签写不进去 / 歌词文件失败。
                    metadataWarning = buildList {
                        if (!tagged) {
                            add("音频格式不支持写入标签")
                        } else {
                            if (!hasCover) add("未取到封面")
                            if (!hasLyric) add("没有歌词")
                        }
                        if (lrcText.isNotBlank() && !sidecarWritten) add("歌词文件保存失败")
                    }.takeIf { it.isNotEmpty() }
                        ?.joinToString("，")
                        ?.let { if (tagged) it else "$it，封面与歌词未封装" },
                )
            )
            Result.success(outcome.uri.toString())
        } catch (e: kotlinx.coroutines.CancellationException) {
            // 用户取消不是失败，交给上层按取消处理。
            throw e
        } catch (e: Exception) {
            emit(current.copy(error = e.message ?: "下载失败"))
            Result.failure(e)
        }
    }

    private suspend fun loadLyric(track: MusicTrack): LyricDocument {
        val lyric = musicRepository.lyric(track.id).getOrNull()
        return lyricRepository.load(
            songId = track.id,
            neteaseLrc = lyric?.lrc,
            neteaseTranslation = lyric?.tlyric,
            neteaseRoman = lyric?.romalrc,
            neteaseWordLevel = lyric?.klyric,
        )
    }

    private fun downloadCover(coverUrl: String): ByteArray? {
        if (coverUrl.isBlank()) return null
        return runCatching {
            val request = Request.Builder()
                .url(coverUrl)
                .get()
                .addHeader("User-Agent", "ClipFlow/Android")
                .build()
            com.qihe.clipflow.util.AppHttp.shared.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.bytes()?.takeIf { it.isNotEmpty() }
            }
        }.getOrNull()
    }

    /**
     * 写同名 .lrc。
     *
     * Android 10+ 的 scoped storage 不允许直接往公共目录写文件（无
     * WRITE_EXTERNAL_STORAGE 时 `File.writeText` 必然失败），所以默认目录走
     * MediaStore.Files 插入；用户自定义目录走 SAF，与音频落在同一处。
     *
     * @return 是否真的写成功。
     */
    private suspend fun writeSidecarLyric(track: MusicTrack, lrc: String, customTree: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val fileName = safeFileName(track) + ".lrc"
                if (customTree.isNotBlank()) {
                    val tree = androidx.documentfile.provider.DocumentFile
                        .fromTreeUri(appContext, android.net.Uri.parse(customTree))
                        ?: return@runCatching false
                    if (!tree.exists() || !tree.canWrite()) return@runCatching false
                    val target = tree.findFile(fileName)?.takeIf { it.isFile }
                        ?: tree.createFile("text/plain", fileName)
                        ?: return@runCatching false
                    appContext.contentResolver.openOutputStream(target.uri)?.use { output ->
                        output.write(lrc.toByteArray(Charsets.UTF_8))
                    } ?: return@runCatching false
                    true
                } else {
                    val resolver = appContext.contentResolver
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                        put(
                            android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                            "${android.os.Environment.DIRECTORY_MUSIC}/ClipFlow"
                        )
                        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val collection = android.provider.MediaStore.Files
                        .getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    val uri = resolver.insert(collection, values) ?: return@runCatching false
                    try {
                        val output = resolver.openOutputStream(uri)
                        if (output == null) {
                            // 拿不到输出流也要清掉 pending 行，否则媒体库留一条空条目。
                            runCatching { resolver.delete(uri, null, null) }
                            return@runCatching false
                        }
                        output.use { stream -> stream.write(lrc.toByteArray(Charsets.UTF_8)) }
                        values.clear()
                        values.put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                        true
                    } catch (e: Exception) {
                        // 写失败要删掉 pending 行，否则媒体库里会留下一条 0 字节条目。
                        runCatching { resolver.delete(uri, null, null) }
                        false
                    }
                }
            }.getOrDefault(false)
        }

    private fun safeFileName(track: MusicTrack): String {
        val raw = listOf(track.name, track.artists)
            .filter { it.isNotBlank() }
            .joinToString(" - ")
            .ifBlank { "ClipFlow_music_${track.id}" }
        return raw.replace(Regex("""[\\/:*?"<>|]"""), "_").take(80)
    }

}

/** 音频 MIME → 文件扩展名。抽成 object 以便脱离 Context 单测。 */
object AudioFileExtensions {
    /**
     * ID3 只能写 MP3，所以这里不做「都当 mp3」的偷懒处理：
     * 非 MPEG 的音源保留自己的扩展名，封装阶段会如实报告标签未写入。
     */
    fun of(mimeType: String): String = when {
        mimeType.contains("mpeg", ignoreCase = true) || mimeType.contains("mp3", ignoreCase = true) -> ".mp3"
        mimeType.contains("mp4", ignoreCase = true) || mimeType.contains("m4a", ignoreCase = true) -> ".m4a"
        mimeType.contains("flac", ignoreCase = true) -> ".flac"
        mimeType.contains("ogg", ignoreCase = true) -> ".ogg"
        mimeType.contains("wav", ignoreCase = true) -> ".wav"
        mimeType.contains("aac", ignoreCase = true) -> ".aac"
        else -> ".mp3"
    }
}
