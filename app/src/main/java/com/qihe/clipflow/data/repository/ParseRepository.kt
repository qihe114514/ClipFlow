package com.qihe.clipflow.data.repository

import com.qihe.clipflow.data.api.RetrofitClient

class ParseRepository(
    private val parsers: Map<SupportedPlatform, PlatformParser> =
        PlatformRegistry.createParsers(
            PlatformApis(
                api = RetrofitClient.apiService,
                douyinPrimaryApi = RetrofitClient.douyinPrimaryApiService,
            )
        )
) {

    suspend fun parse(
        platform: SupportedPlatform,
        rawInput: String,
        route: DouyinParseRoute = DouyinParseRoute.PRIMARY
    ): Result<ParseResult> {
        val parser = parsers.getValue(platform)
        return parser.parse(normalize(platform, rawInput), route)
    }

    fun normalize(
        platform: SupportedPlatform,
        rawInput: String
    ): String {
        return parsers.getValue(platform).normalizeInput(rawInput)
    }

    /** 自动识别平台后解析，用于合并后的视频解析入口。 */
    suspend fun parseAuto(rawInput: String): Result<DetectedParse> {
        val platform = PlatformMatcher.detect(rawInput)
            ?: return Result.failure(
                ParseException(ParseFailure(ParseErrorKind.INVALID_INPUT))
            )
        val normalized = normalize(platform, rawInput)
        return parse(platform, normalized).map { DetectedParse(platform, normalized, it) }
    }
}

/** 自动识别后的一次解析结果，附带实际命中的平台，供历史记录与 UI 使用。 */
data class DetectedParse(
    val platform: SupportedPlatform,
    val normalizedInput: String,
    val result: ParseResult
)
