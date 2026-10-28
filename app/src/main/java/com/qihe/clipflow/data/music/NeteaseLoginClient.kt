package com.qihe.clipflow.data.music

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.qihe.clipflow.util.AppHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

class NeteaseLoginClient(
    private val gson: Gson = Gson(),
    private val client: OkHttpClient = AppHttp.shared,
    private val loginBase: String = "https://interface.music.163.com",
    private val accountBase: String = "https://music.163.com",
) {

    suspend fun createQrCode(): Result<NeteaseQrCode> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            val json = post("/api/login/qrcode/unikey", mapOf("type" to QR_PROTOCOL_TYPE)).first
            val key = json.get("unikey")?.asString
            if (json.get("code")?.asInt != 200 || key.isNullOrBlank()) {
                throw IOException(json.get("message")?.asString ?: "二维码获取失败")
            }
            NeteaseQrCode(key = key, url = "https://music.163.com/login?codekey=$key")
        }
    }

    suspend fun poll(key: String): Result<NeteaseQrPoll> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            val (json, setCookies) = post(
                path = "/api/login/qrcode/client/login",
                form = mapOf("key" to key, "type" to QR_PROTOCOL_TYPE),
            )
            when (json.get("code")?.asInt) {
                800 -> NeteaseQrPoll(NeteaseQrStatus.EXPIRED, message = "二维码已过期")
                801 -> NeteaseQrPoll(NeteaseQrStatus.WAITING)
                802 -> NeteaseQrPoll(NeteaseQrStatus.SCANNED)
                803 -> {
                    val cookie = setCookies
                        .joinToString("; ") { it.substringBefore(';').trim() }
                        .takeIf { it.contains("MUSIC_U") }
                        ?: json.get("cookie")?.asString?.takeIf { it.isNotBlank() }
                    if (cookie.isNullOrBlank()) {
                        NeteaseQrPoll(NeteaseQrStatus.ERROR, message = "登录成功但未拿到凭证")
                    } else {
                        NeteaseQrPoll(NeteaseQrStatus.SUCCESS, cookie = cookie)
                    }
                }
                8821, -462 -> NeteaseQrPoll(
                    NeteaseQrStatus.ERROR,
                    message = "网易云要求验证当前登录环境，请更换网络后重试",
                )
                else -> NeteaseQrPoll(
                    NeteaseQrStatus.ERROR,
                    message = json.get("message")?.asString ?: "登录状态未知",
                )
            }
        }
    }

    suspend fun fetchAccount(cookie: String): Result<NeteaseAccount> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            val json = get("/api/nuser/account/get", cookie)
            val profile = json.getAsJsonObject("profile")
                ?: throw IOException("登录状态无效，请重新扫码")
            val account = NeteaseAccount(
                userId = profile.get("userId")?.asLong ?: 0L,
                nickname = profile.get("nickname")?.asString.orEmpty().ifBlank { "网易云用户" },
                avatarUrl = profile.get("avatarUrl")?.asString.orEmpty().replace("http://", "https://"),
                vipType = profile.get("vipType")?.asInt ?: 0,
            )
            NeteaseSessionStore.save(NeteaseSession(cookie = cookie, account = account))
            account
        }
    }

    private fun post(path: String, form: Map<String, String>): Pair<JsonObject, List<String>> {
        val body = form.entries.joinToString("&") { (key, value) ->
            "$key=" + URLEncoder.encode(value, "UTF-8")
        }.toRequestBody()
        val request = Request.Builder()
            .url("$loginBase$path")
            .post(body)
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", LOGIN_UA)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .build()
        return client.newCall(request).execute().use { response ->
            parseJson(response.body?.string().orEmpty()) to response.headers("Set-Cookie")
        }
    }

    private fun get(path: String, cookie: String): JsonObject {
        val request = Request.Builder()
            .url("$accountBase$path")
            .get()
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", LOGIN_UA)
            .header("Accept", "application/json")
            .header("Cookie", cookie)
            .build()
        return client.newCall(request).execute().use { response ->
            parseJson(response.body?.string().orEmpty())
        }
    }

    private fun parseJson(text: String): JsonObject {
        if (text.isBlank()) throw IOException("网易云返回空响应")
        return runCatching { gson.fromJson(text, JsonObject::class.java) }.getOrNull()
            ?: throw IOException("网易云返回了无法解析的数据")
    }

    private fun String.toRequestBody() = okhttp3.RequestBody.create(FORM_MEDIA_TYPE, this)

    internal companion object {
        val FORM_MEDIA_TYPE = "application/x-www-form-urlencoded".toMediaType()
        const val QR_PROTOCOL_TYPE = "3"
        const val LOGIN_UA = "NeteaseMusicDesktop/2.3.17.1034"
    }
}
