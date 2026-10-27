package com.qihe.clipflow.data.music.download

import android.content.Context
import com.qihe.clipflow.data.api.model.ContentType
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
import com.qihe.clipflow.util.DownloadState
import com.qihe.clipflow.util.MediaStoreHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** 单曲下载的阶段，进度条按阶段加权合成。 */
enum class MusicDownloadPhase { PREPARING, AUDIO, LYRIC, COVER, TAGGING, SAVING, DONE }

data class MusicDownloadProgress(
    val track: MusicTrack,
    val phase: MusicDownloadPhase = MusicDownloadPhase.PREPARING,
    val fraction: Float = 0f,
    val speedText: String = "",
    val error: String? = null,
    val savedUri: String? = null,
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

    private val coverClient = OkHttpClient()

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
            val fileName = safeFileName(track) + ".mp3"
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
            val lrcText = LyricSerializer.toInlineLrc(lyricDoc)
            Id3Tagger.write(
                audioFile,
                Id3Tagger.Tag(
                    title = track.name,
                    artist = track.artists,
                    album = track.album,
                    lyric = if (lyricDoc.isEmpty) "" else LyricSerializer.toLrc(lyricDoc),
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
            if (lrcText.isNotBlank()) {
                writeSidecarLyric(track, lrcText, customTree)
            }

            audioFile.delete()
            emit(current.copy(phase = MusicDownloadPhase.DONE, fraction = 1f, savedUri = outcome.uri.toString()))
            Result.success(outcome.uri.toString())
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
            coverClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                response.body?.bytes()?.takeIf { it.isNotEmpty() }
            }
        }.getOrNull()
    }

    /**
     * 写同名 .lrc：自定义目录走 SAF（与音频落在同一处），
     * 默认目录写到 Music/ClipFlow。两条路径都失败时静默放弃。
     */
    private suspend fun writeSidecarLyric(track: MusicTrack, lrc: String, customTree: String) {
        runCatching {
            withContext(Dispatchers.IO) {
                val fileName = safeFileName(track) + ".lrc"
                if (customTree.isNotBlank()) {
                    val tree = androidx.documentfile.provider.DocumentFile
                        .fromTreeUri(appContext, android.net.Uri.parse(customTree))
                        ?: return@withContext
                    if (!tree.exists() || !tree.canWrite()) return@withContext
                    val target = tree.findFile(fileName)?.takeIf { it.isFile }
                        ?: tree.createFile("text/plain", fileName)
                        ?: return@withContext
                    appContext.contentResolver.openOutputStream(target.uri)?.use { output ->
                        output.write(lrc.toByteArray(Charsets.UTF_8))
                    }
                } else {
                    val dir = File(
                        android.os.Environment.getExternalStoragePublicDirectory(
                            android.os.Environment.DIRECTORY_MUSIC
                        ),
                        "ClipFlow"
                    )
                    if (dir.exists() || dir.mkdirs()) {
                        File(dir, fileName).writeText(lrc, Charsets.UTF_8)
                    }
                }
            }
        }
    }

    private fun safeFileName(track: MusicTrack): String {
        val raw = listOf(track.name, track.artists)
            .filter { it.isNotBlank() }
            .joinToString(" - ")
            .ifBlank { "ClipFlow_music_${track.id}" }
        return raw.replace(Regex("""[\\/:*?"<>|]"""), "_").take(80)
    }
}
