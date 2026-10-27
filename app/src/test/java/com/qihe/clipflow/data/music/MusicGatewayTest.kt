package com.qihe.clipflow.data.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 网关判定的边界条件。
 *
 * 之前把任何 `code:-1` 都当成「没有音乐路由」，会把密钥失效误判成路由缺失，
 * 从而静默降级到无密钥网关、掩盖密钥问题。
 */
class MusicGatewayTest {

    @Test
    fun missingRouteIsDetected() {
        assertTrue(
            MusicApiClient.isMissingRoute(
                """{"code":-1,"data":null,"error":"接口不存在","message":"接口不存在"}"""
            )
        )
        assertTrue(MusicApiClient.isMissingRoute("""{"error":"Not Found"}"""))
    }

    @Test
    fun authFailureIsNotTreatedAsMissingRoute() {
        // 密钥无效：属于鉴权问题，不能当成路由不存在而降级。
        assertFalse(
            MusicApiClient.isMissingRoute("""{"code":-1,"data":null,"error":"API Key无效"}""")
        )
        assertFalse(
            MusicApiClient.isMissingRoute("""{"code":-1,"error":"Unauthorized Exception"}""")
        )
    }

    @Test
    fun blankOrSuccessBodyIsNotMissingRoute() {
        assertFalse(MusicApiClient.isMissingRoute(""))
        assertFalse(MusicApiClient.isMissingRoute("""{"code":200,"data":{"name":"晴天"}}"""))
    }

    @Test
    fun nonJsonBodyIsNotMissingRoute() {
        // 上游返回 HTML 时不代表路由不存在（可能是网关维护页）。
        assertFalse(MusicApiClient.isMissingRoute("<!doctype html><html></html>"))
    }
}
