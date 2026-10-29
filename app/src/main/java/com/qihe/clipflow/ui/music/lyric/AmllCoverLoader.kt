package com.qihe.clipflow.ui.music.lyric

import android.util.Base64
import com.qihe.clipflow.util.AppHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.net.Inet4Address
import java.net.InetAddress

internal fun isPublicHttpUrl(url: HttpUrl): Boolean {
    if (url.scheme != "http" && url.scheme != "https") return false
    if (url.host.equals("localhost", ignoreCase = true) || url.host.endsWith(".localhost", true)) return false
    return runCatching {
        InetAddress.getAllByName(url.host).all { address ->
            if (address !is Inet4Address || address.isAnyLocalAddress || address.isLoopbackAddress ||
                address.isLinkLocalAddress || address.isSiteLocalAddress || address.isMulticastAddress
            ) return@all false
            val b = address.address.map { it.toInt() and 0xff }
            val first = b[0]
            val second = b[1]
            val third = b[2]
            first !in 0..10 && first != 127 && first < 224 &&
                !(first == 100 && second in 64..127) &&
                !(first == 169 && second == 254) && !(first == 172 && second in 16..31) &&
                !(first == 192 && second == 0) && !(first == 192 && second == 168) &&
                !(first == 192 && second == 31 && third == 0) &&
                !(first == 192 && second == 52 && third == 193) &&
                !(first == 192 && second == 88 && third == 99) &&
                !(first == 192 && second == 175 && third == 48) &&
                !(first == 198 && second in 18..19) &&
                !(first == 198 && second == 51 && third == 100) &&
                !(first == 203 && second == 0 && third == 113)
        }
    }.getOrDefault(false)
}

private val coverDataCache = java.util.Collections.synchronizedMap(
    object : LinkedHashMap<String, String>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > 4
    },
)

internal suspend fun loadPublicCoverDataUrl(url: String): String? = withContext(Dispatchers.IO) {
    coverDataCache[url]?.let { return@withContext it }
    val httpUrl = url.toHttpUrlOrNull()?.takeIf(::isPublicHttpUrl) ?: return@withContext null
    runCatching {
        AppHttp.shared.newBuilder().followRedirects(false).followSslRedirects(false).build()
            .newCall(Request.Builder().url(httpUrl).build()).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val type = response.header("Content-Type")?.substringBefore(';')?.takeIf {
                it == "image/jpeg" || it == "image/png" || it == "image/webp"
            } ?: return@use null
            val body = response.body ?: return@use null
            if (body.contentLength() > 2_000_000) return@use null
            val bytes = body.byteStream().use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16_384)
                while (output.size() <= 2_000_000) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            if (bytes.size > 2_000_000) return@use null
            val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            if (options.outWidth <= 0 || options.outHeight <= 0 ||
                options.outWidth.toLong() * options.outHeight.toLong() > 16_000_000L
            ) return@use null
            ("data:$type;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)).also {
                coverDataCache[url] = it
            }
        }
    }.getOrNull()
}
