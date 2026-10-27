package com.qihe.clipflow.data.music

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.qihe.clipflow.util.AppHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException

class MusicRepository(
    private val gson: Gson = Gson(),
) {

    // 网关在首次探测后才确定，所以每次调用都从单例取，不能在构造期固化。
    private val api: NeteaseMusicApi get() = MusicApiClient.api


    suspend fun search(keyword: String, limit: Int = 30, offset: Int = 0): Result<List<MusicTrack>> =
        withContext(Dispatchers.IO) {
            rethrowOnCancel {
                MusicApiClient.ensureGateway()
                val response = api.search(keyword = keyword, limit = limit, offset = offset)
                if (response.code != 200) {
                    throw IOException(response.msg ?: "搜索失败（code=${response.code}）")
                }
                response.data?.songs.orEmpty().map { it.toTrack() }
            }
        }

    suspend fun songDetail(songId: Long): Result<MusicTrack> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            MusicApiClient.ensureGateway()
            val envelope = api.query(type = "song", id = songId.toString())
            val detail = envelope.decode<NeteaseSongDetail>()
            if (envelope.code != 200 || detail == null) {
                throw IOException(envelope.msg ?: "获取歌曲信息失败")
            }
            MusicTrack(
                id = detail.id.takeIf { it > 0 } ?: songId,
                name = detail.name.orEmpty(),
                artists = detail.singer.orEmpty(),
                album = detail.album.orEmpty(),
                coverUrl = detail.picImg.orEmpty().httpsUrl(),
            )
        }
    }

    /** 解析播放直链。接口返回的 level/br 目前固定为标准音质。 */
    suspend fun songUrls(songId: Long, quality: MusicQuality = MusicQuality.STANDARD): Result<List<NeteaseSongUrl>> =
        withContext(Dispatchers.IO) {
            rethrowOnCancel {
                MusicApiClient.ensureGateway()
                val envelope = api.query(
                    type = "url",
                    id = songId.toString(),
                    level = quality.apiValue,
                )
                val urls = envelope.decodeList<NeteaseSongUrl>()
                if (envelope.code != 200 || urls.isEmpty()) {
                    throw IOException(envelope.msg ?: "获取播放链接失败")
                }
                urls
            }
        }

    suspend fun lyric(songId: Long): Result<NeteaseLyric> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            MusicApiClient.ensureGateway()
            val envelope = api.query(type = "lyric", id = songId.toString())
            val lyric = envelope.decode<NeteaseLyric>()
            if (envelope.code != 200 || lyric == null) {
                throw IOException(envelope.msg ?: "获取歌词失败")
            }
            lyric
        }
    }

    suspend fun playlist(playlistId: Long): Result<MusicCollection> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            MusicApiClient.ensureGateway()
            val envelope = api.query(type = "playlist", id = playlistId.toString())
            val data = envelope.decode<NeteasePlaylist>()
            if (envelope.code != 200 || data == null) {
                throw IOException(envelope.msg ?: "获取歌单失败")
            }
            MusicCollection(
                id = data.id.takeIf { it > 0 } ?: playlistId,
                name = data.name.orEmpty(),
                coverUrl = data.coverImgUrl.orEmpty().httpsUrl(),
                creator = data.creator.orEmpty(),
                description = data.description.orEmpty(),
                trackCount = data.trackCount,
                tracks = data.tracks.orEmpty().map { it.toTrack() },
            )
        }
    }

    suspend fun album(albumId: Long): Result<MusicCollection> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            MusicApiClient.ensureGateway()
            val envelope = api.query(type = "album", id = albumId.toString())
            val data = envelope.decode<NeteaseAlbum>()
            if (envelope.code != 200 || data == null) {
                throw IOException(envelope.msg ?: "获取专辑失败")
            }
            MusicCollection(
                id = data.id.takeIf { it > 0 } ?: albumId,
                name = data.name.orEmpty(),
                coverUrl = data.coverImgUrl.orEmpty().httpsUrl(),
                creator = data.artist.orEmpty(),
                description = data.description.orEmpty(),
                trackCount = data.songs.orEmpty().size,
                tracks = data.songs.orEmpty().map { it.toTrack() },
            )
        }
    }

    /**
     * 跟随 302 拿到可直接播放/下载的最终地址。
     *
     * 网易云 `song/media/outer/url` 对无权或无版权的曲目会 302 到 `/404`，
     * 这种情况在播放器里只表现为“加载失败”，所以提前判出来并给出明确提示。
     */
    suspend fun resolveStreamUrl(audioUrl: String): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            val request = Request.Builder()
                .url(audioUrl)
                .get()
                .header("Range", "bytes=0-1")
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()
            AppHttp.shared.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                val contentType = response.header("Content-Type").orEmpty()
                if (!response.isSuccessful && response.code != 206) {
                    throw IOException("音频不可用（HTTP ${response.code}）")
                }
                if (contentType.contains("text/html", ignoreCase = true) || finalUrl.contains("/404")) {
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
                    mimeType = contentType.substringBefore(';').trim(),
                )
            }
        }
    }

    private inline fun <reified T> NeteaseEnvelope<JsonElement>.decode(): T? {
        val element = data ?: return null
        if (element.isJsonNull) return null
        return rethrowOnCancel { gson.fromJson(element, T::class.java) }.getOrNull()
    }

    private inline fun <reified T> NeteaseEnvelope<JsonElement>.decodeList(): List<T> {
        val element = data ?: return emptyList()
        if (element.isJsonNull) return emptyList()
        if (element.isJsonArray) {
            return element.asJsonArray.mapNotNull { item ->
                rethrowOnCancel { gson.fromJson(item, T::class.java) }.getOrNull()
            }
        }
        return listOfNotNull(rethrowOnCancel { gson.fromJson(element, T::class.java) }.getOrNull())
    }
}

internal fun String.httpsUrl(): String = when {
    isBlank() -> ""
    startsWith("http://") -> "https://" + removePrefix("http://")
    else -> this
}

internal fun NeteaseSongBrief.toTrack(): MusicTrack = MusicTrack(
    id = id,
    name = name.orEmpty(),
    artists = artists.orEmpty(),
    album = album.orEmpty(),
    coverUrl = picUrl.orEmpty().httpsUrl(),
    durationMs = duration ?: 0,
)
