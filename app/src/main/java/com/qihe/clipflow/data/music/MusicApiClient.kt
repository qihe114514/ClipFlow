package com.qihe.clipflow.data.music

import com.qihe.clipflow.BuildConfig
import com.qihe.clipflow.util.AppHttp
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import com.google.gson.GsonBuilder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

interface NeteaseMusicApi {
    @GET("api/163_music")
    suspend fun query(
        @Query("type") type: String,
        @Query("id") id: String? = null,
        @Query("ids") ids: String? = null,
        @Query("s") keyword: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("offset") offset: Int? = null,
        @Query("level") level: String? = null,
    ): NeteaseEnvelope<com.google.gson.JsonElement>

    @GET("api/163_music")
    suspend fun search(
        @Query("type") type: String = "search",
        @Query("s") keyword: String,
        @Query("limit") limit: Int = 20,
        @Query("offset") offset: Int = 0,
    ): NeteaseEnvelope<NeteaseSearchData>
}

/**
 * 音乐接口客户端。
 *
 * 主网关 `api-new.ifphp.com` 与抖音解析共用同一密钥，但它的接口市场目前
 * 只上架了视频/工具类接口、没有音乐路由（`/api/163_music` 返回「接口不存在」）。
 * 音乐能力实际落在同一运营方的 `api.bugpk.com`，且不需要 API Key。
 *
 * 因此这里按顺序探测：先用带密钥的主网关，一旦判定该网关没有音乐接口，
 * 就在本次进程内永久切到备用网关，避免每首歌都白跑一次失败请求。
 */
object MusicApiClient {

    private const val PRIMARY_BASE = "https://api-new.ifphp.com/"
    private const val FALLBACK_BASE = "https://api.bugpk.com/"

    private val http: OkHttpClient by lazy {
        AppHttp.shared.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                        .addHeader("Accept", "application/json")
                        .build()
                )
            }
            .build()
    }

    private val gson = GsonBuilder().setLenient().create()

    /** 已经确定可用的 base url；null 表示尚未探测。 */
    private val resolvedBase = AtomicReference<String?>(null)

    private val apiCache = java.util.concurrent.ConcurrentHashMap<String, NeteaseMusicApi>()

    val api: NeteaseMusicApi
        get() = apiFor(resolvedBase.get() ?: FALLBACK_BASE)

    private fun apiFor(baseUrl: String): NeteaseMusicApi =
        apiCache.getOrPut(baseUrl) {
            Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(clientFor(baseUrl))
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
                .create(NeteaseMusicApi::class.java)
        }

    /** 只有主网关需要密钥；备用网关带了反而 401。 */
    private fun clientFor(baseUrl: String): OkHttpClient =
        if (baseUrl == PRIMARY_BASE && BuildConfig.DOUYIN_API_KEY.isNotBlank()) {
            http.newBuilder()
                .addInterceptor { chain ->
                    chain.proceed(
                        chain.request().newBuilder()
                            .addHeader("X-API-Key", BuildConfig.DOUYIN_API_KEY)
                            .build()
                    )
                }
                .build()
        } else {
            http
        }

    /**
     * 在第一次音乐请求前调用：确认主网关上是否存在音乐接口。
     *
     * 只有在拿到明确响应、且该响应表明「接口不存在」时才切到备用网关。
     * 网络异常（离线、DNS、超时）不写死结论——否则一次断网就会把整个进程
     * 永久钉在备用网关上，恢复网络后也不会重试。
     */
    suspend fun ensureGateway(): String {
        resolvedBase.get()?.let { return it }
        val probe = runCatching {
            val request = Request.Builder()
                .url("${PRIMARY_BASE}api/163_music?type=song&id=186016")
                .header("X-API-Key", BuildConfig.DOUYIN_API_KEY)
                .build()
            http.newCall(request).execute().use { response ->
                response.body?.string().orEmpty()
            }
        }.getOrNull()

        // 探测失败（null）时返回主网关，但不落定，下次调用会再试。
        if (probe == null) return PRIMARY_BASE

        val base = if (isMissingRoute(probe)) FALLBACK_BASE else PRIMARY_BASE
        resolvedBase.compareAndSet(null, base)
        return resolvedBase.get() ?: base
    }

    /**
     * 网关对未上架路由的统一响应。
     *
     * 注意不能只看 `"code":-1`：密钥失效时同样返回 code=-1（「API Key无效」），
     * 那属于鉴权问题而不是路由缺失，误判会掩盖密钥轮换，也会静默降级到无密钥网关。
     */
    internal fun isMissingRoute(body: String): Boolean {
        if (body.isBlank()) return false
        val routeMissing = body.contains("接口不存在") ||
            body.contains("\"error\":\"Not Found\"") ||
            body.contains("Not Found")
        val authFailure = body.contains("API Key") || body.contains("Unauthorized")
        return routeMissing && !authFailure
    }

    /**
     * 163cn.tv 分享短链需要跟随重定向才能拿到真实 id。
     *
     * 用 GET 而不是 HEAD：不少短链服务对 HEAD 返回 405 或空重定向；
     * 这里拿到重定向目标后立刻关闭，不读取正文。
     */
    fun resolveShortLink(shortUrl: String): String? = runCatching {
        val request = Request.Builder()
            .url(shortUrl)
            .get()
            .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            .build()
        http.newCall(request).execute().use { response -> response.request.url.toString() }
    }.getOrNull()
}
