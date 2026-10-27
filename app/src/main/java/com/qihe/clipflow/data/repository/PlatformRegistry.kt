package com.qihe.clipflow.data.repository

import com.qihe.clipflow.data.api.ApiService
import com.qihe.clipflow.data.api.DouyinPrimaryApiService

data class PlatformApis(
    val api: ApiService,
    val douyinPrimaryApi: DouyinPrimaryApiService,
)

data class PlatformDescriptor(
    val platform: SupportedPlatform,
    val historyKey: String,
    val fallbackContentType: String? = null,
    val defaultTitle: (ParseResult) -> String,
    val errorMessage: (ParseFailure) -> String
)

/**
 * New platforms add one parser adapter and one registration here. Existing adapters stay unchanged.
 */
data class PlatformRegistration(
    val descriptor: PlatformDescriptor,
    val createParser: (PlatformApis) -> PlatformParser
)

object PlatformRegistry {
    private val registrations = listOf(
        PlatformRegistration(
            descriptor = PlatformDescriptor(
                platform = SupportedPlatform.DOUYIN,
                historyKey = "douyin",
                defaultTitle = { result ->
                    if (result.contentType.isNotEmpty()) {
                        "抖音 ${result.contentType}"
                    } else {
                        "抖音作品"
                    }
                },
                errorMessage = { failure ->
                    when (failure.kind) {
                        ParseErrorKind.EMPTY_INPUT -> "请粘贴抖音分享链接"
                        ParseErrorKind.INVALID_INPUT -> "请输入有效的抖音链接"
                        ParseErrorKind.REMOTE_FAILURE -> failure.detail ?: "解析失败，请稍后重试"
                        ParseErrorKind.NO_DOWNLOADABLE_CONTENT -> "未找到可下载的内容"
                        ParseErrorKind.UNEXPECTED -> "解析失败，请检查链接后重试"
                    }
                }
            ),
            createParser = { DouyinPlatformParser(it.douyinPrimaryApi) }
        ),
        PlatformRegistration(
            descriptor = PlatformDescriptor(
                platform = SupportedPlatform.XIAOHONGSHU,
                historyKey = "xiaohongshu",
                fallbackContentType = "note",
                defaultTitle = { "小红书笔记" },
                errorMessage = { failure ->
                    when (failure.kind) {
                        ParseErrorKind.EMPTY_INPUT -> "请粘贴小红书分享链接"
                        ParseErrorKind.INVALID_INPUT -> "请输入有效的小红书链接"
                        ParseErrorKind.REMOTE_FAILURE -> failure.detail ?: "解析失败，请确认链接是否有效"
                        ParseErrorKind.NO_DOWNLOADABLE_CONTENT -> "未找到可下载的内容，请确认链接是否有效"
                        ParseErrorKind.UNEXPECTED -> "解析失败，请检查链接后重试"
                    }
                }
            ),
            createParser = { XiaohongshuPlatformParser(it.api) }
        ),
        PlatformRegistration(
            descriptor = PlatformDescriptor(
                platform = SupportedPlatform.BILIBILI,
                historyKey = "bilibili",
                fallbackContentType = "video",
                defaultTitle = { "B站视频" },
                errorMessage = { failure ->
                    when (failure.kind) {
                        ParseErrorKind.EMPTY_INPUT -> "请粘贴 B 站视频链接"
                        ParseErrorKind.INVALID_INPUT -> "请输入有效的 B 站视频链接"
                        ParseErrorKind.REMOTE_FAILURE -> failure.detail ?: "B 站解析失败，请稍后重试"
                        ParseErrorKind.NO_DOWNLOADABLE_CONTENT -> "没有可用的 B 站视频流"
                        ParseErrorKind.UNEXPECTED -> "B 站解析失败，请检查链接后重试"
                    }
                }
            ),
            createParser = { BilibiliPlatformParser() }
        )
    )

    private val registrationsByPlatform = registrations.associateBy { it.descriptor.platform }

    fun descriptor(platform: SupportedPlatform): PlatformDescriptor {
        return registrationsByPlatform.getValue(platform).descriptor
    }

    fun createParsers(apis: PlatformApis): Map<SupportedPlatform, PlatformParser> {
        return registrations.associate { registration ->
            val parser = registration.createParser(apis)
            parser.platform to parser
        }
    }
}

/**
 * 合并入口的平台识别：粘贴任意受支持平台的链接，判断它属于哪个解析器。
 * 保持纯函数以便单测，不触碰网络与 Android 框架。
 */
object PlatformMatcher {

    private val bilibiliHosts = listOf("bilibili.com", "b23.tv")
    private val douyinHosts = listOf("douyin.com", "iesdouyin.com")
    private val xiaohongshuHosts = listOf("xhslink.com", "xiaohongshu.com")

    /** 平台识别顺序：短链域名优先，避免分享文本里混杂多个域名时误判。 */
    private val ordered: List<Pair<SupportedPlatform, List<String>>> = listOf(
        SupportedPlatform.XIAOHONGSHU to xiaohongshuHosts,
        SupportedPlatform.BILIBILI to bilibiliHosts,
        SupportedPlatform.DOUYIN to douyinHosts,
    )

    fun detect(rawInput: String?): SupportedPlatform? {
        val value = rawInput?.trim().orEmpty()
        if (value.isEmpty()) return null
        return ordered.firstOrNull { (_, hosts) ->
            hosts.any { host -> value.contains(host, ignoreCase = true) }
        }?.first
    }

    /** 该入口是否支持这条输入（用于输入框提示与错误文案）。 */
    fun supports(rawInput: String?): Boolean = detect(rawInput) != null
}
