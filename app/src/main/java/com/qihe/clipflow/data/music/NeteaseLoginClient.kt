package com.qihe.clipflow.data.music

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.qihe.clipflow.util.AppHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

/**
 * 网易云扫码登录。
 *
 * 官方 Web 端二维码接口：
 * 1. `POST /api/login/qrcode/unikey` 拿 key；
 * 2. 二维码内容为 `https://music.163.com/login?codekey=<key>`；
 * 3. 轮询 `POST /api/login/qrcode/client/login`：
 *    800 过期 / 801 等待扫码 / 802 已扫码待确认 / 803 登录成功。
 *
 * 803 的响应会 Set-Cookie（MUSIC_U 等），把它整串保存下来即可作为后续请求的登录态。
 */
class NeteaseLoginClient(
    private val gson: Gson = Gson(),
) {

    suspend fun createQrCode(): Result<NeteaseQrCode> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            val json = post(
                path = "/api/login/qrcode/unikey",
                form = mapOf("type" to "1"),
            )
            val key = json.get("unikey")?.asString
            if (json.get("code")?.asInt != 200 || key.isNullOrBlank()) {
                throw IOException(json.get("message")?.asString ?: "二维码获取失败")
            }
            NeteaseQrCode(key = key, url = "https://music.163.com/login?codekey=$key")
        }
    }

    /**
     * 轮询扫码状态。
     * @return 成功时 [NeteaseQrPoll.cookie] 为完整 Cookie 串。
     */
    suspend fun poll(key: String): Result<NeteaseQrPoll> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            val (json, setCookies) = postWithHeaders(
                path = "/api/login/qrcode/client/login",
                form = mapOf("key" to key, "type" to "1"),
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
                else -> NeteaseQrPoll(
                    NeteaseQrStatus.ERROR,
                    message = json.get("message")?.asString ?: "登录状态未知",
                )
            }
        }
    }

    /** 用 Cookie 换取账号资料并落盘。 */
    suspend fun fetchAccount(cookie: String): Result<NeteaseAccount> = withContext(Dispatchers.IO) {
        rethrowOnCancel {
            val json = get("/api/nuser/account/get", emptyMap(), cookie)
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

    private fun post(path: String, form: Map<String, String>): JsonObject =
        postWithHeaders(path, form).first

    private fun postWithHeaders(path: String, form: Map<String, String>): Pair<JsonObject, List<String>> {
        val body = form.entries.joinToString("&") { (key, value) ->
            "$key=" + URLEncoder.encode(value, "UTF-8")
        }.toRequestBody()
        val request = Request.Builder()
            .url("$BASE$path")
            .post(body)
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", UA)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .build()
        return AppHttp.shared.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            val json = parseJson(text)
            json to response.headers("Set-Cookie")
        }
    }

    private fun get(path: String, params: Map<String, String>, cookie: String): JsonObject {
        val query = params.entries.joinToString("&") { (key, value) ->
            "$key=" + URLEncoder.encode(value, "UTF-8")
        }
        val url = if (query.isEmpty()) "$BASE$path" else "$BASE$path?$query"
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("Referer", "https://music.163.com/")
            .header("User-Agent", UA)
            .header("Accept", "application/json")
        if (cookie.isNotBlank()) builder.header("Cookie", cookie)
        return AppHttp.shared.newCall(builder.build()).execute().use { response ->
            parseJson(response.body?.string().orEmpty())
        }
    }

    private fun parseJson(text: String): JsonObject {
        if (text.isBlank()) throw IOException("网易云返回空响应")
        return runCatching { gson.fromJson(text, JsonObject::class.java) }.getOrNull()
            ?: throw IOException("网易云返回了无法解析的数据")
    }

    private fun String.toRequestBody() =
        okhttp3.RequestBody.create(FORM_MEDIA_TYPE, this)

    private companion object {
        val FORM_MEDIA_TYPE = "application/x-www-form-urlencoded".toMediaType()

        const val BASE = "https://music.163.com"
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
    }
}
