package com.qihe.clipflow.data.music

import com.qihe.clipflow.util.AppHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException

/**
 * 音乐仓库：把接口能力收拢成页面需要的几个动作。
 *
 * 音源地址拿到的是 `song/media/outer/url` 这类会 302 的地址，
 * 必须跟随重定向才是真正的 CDN 直链，否则 ExoPlayer 会因为
 * 跳到 HTML 错误页而报「无法解析」。
 */
class MusicRepository(
    private val api: NeteaseApiClient = NeteaseApiClient(),
) {

    suspend fun search(keyword: String, limit: Int = 40, offset: Int = 0): Result<List<MusicTrack>> =
        api.search(keyword, limit, offset)

    suspend fun songDetail(songId: Long): Result<MusicTrack> = api.songDetail(songId)

    suspend fun playlist(playlistId: Long): Result<MusicCollection> = api.playlist(playlistId)

    suspend fun album(albumId: Long): Result<MusicCollection> = api.album(albumId)

    suspend fun lyric(songId: Long): Result<NeteaseLyric> = api.lyric(songId)

    suspend fun userPlaylists(userId: Long): Result<List<MusicCollection>> = api.userPlaylists(userId)

    /** 解析播放直链；跟随 302 并识别「跳到了 404 页」。 */
    suspend fun resolveStreamUrl(audioUrl: String): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            val request = Request.Builder()
                .url(audioUrl)
                .get()
                .header("Range", "bytes=0-1")
                .addHeader("User-Agent", UA)
                .build()
            AppHttp.shared.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                val contentType = response.header("Content-Type").orEmpty()
                if (!response.isSuccessful && response.code != 206) {
                    throw IOException("音频不可用（HTTP ${response.code}）")
                }
                if (contentType.contains("text/html", true) || finalUrl.contains("/404")) {
                    throw IOException("这首歌暂无可用音源")
                }
                val contentLength = response.header("Content-Range")
                    ?.substringAfter('/')
                    ?.trim()
                    ?.toLongOrNull()
                    ?: response.body?.contentLength()?.takeIf { it > 0 }
                    ?: 0L
                ResolvedStream(
                    url = finalUrl,
                    contentLength = contentLength,
                    mimeType = contentType.substringBefore(';').trim().ifBlank { "audio/mpeg" },
                )
            }
        }
    }

    /** 取直链一步到位，播放器与下载器共用。 */
    suspend fun resolvePlayable(
        track: MusicTrack,
        quality: MusicQuality = MusicQuality.STANDARD,
    ): Result<ResolvedStream> {
        if (track.audioUrl.isNotBlank()) return resolveStreamUrl(track.audioUrl)
        return api.songUrl(track.id, quality).fold(
            onSuccess = { songUrl ->
                val url = songUrl.url.orEmpty()
                if (url.isBlank()) Result.failure(IOException("这首歌暂无可用音源"))
                else resolveStreamUrl(url)
            },
            onFailure = { Result.failure(it) },
        )
    }

    private companion object {
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36"
    }
}
