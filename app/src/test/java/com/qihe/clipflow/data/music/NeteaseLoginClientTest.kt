package com.qihe.clipflow.data.music

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseLoginClientTest {
    @Test
    fun qrKeyAndPollUseCurrentProtocolAndLoginHost() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""{"code":200,"unikey":"test-key"}"""))
        server.enqueue(MockResponse().setBody("""{"code":801}"""))
        server.start()
        val client = NeteaseLoginClient(
            client = OkHttpClient(),
            loginBase = server.url("/").toString().trimEnd('/'),
        )
        assertTrue(client.createQrCode().isSuccess)
        assertEquals(NeteaseQrStatus.WAITING, client.poll("test-key").getOrThrow().status)
        repeat(2) { index ->
            val request = server.takeRequest()
            assertTrue(request.requestUrl.toString().startsWith(server.url("/api/login/qrcode/").toString()))
            assertTrue(request.body.readUtf8().contains("type=3"))
            assertEquals(NeteaseLoginClient.LOGIN_UA, request.getHeader("User-Agent"))
        }
        server.shutdown()
    }

    @Test
    fun rejectedConfirmationGivesActionableMessage() = runTest {
        val server = MockWebServer().apply { start() }
        server.enqueue(MockResponse().setBody("""{"code":8821,"message":"请切换其他登录方式或升级新版本再试"}"""))
        val client = NeteaseLoginClient(client = OkHttpClient(), loginBase = server.url("/").toString().trimEnd('/'))
        val result = client.poll("key").getOrThrow()
        assertEquals(NeteaseQrStatus.ERROR, result.status)
        assertTrue(result.message!!.contains("更换网络"))
        server.shutdown()
    }

    @Test
    fun successfulResponseKeepsOnlyCookiePairs() = runTest {
        val server = MockWebServer().apply { start() }
        server.enqueue(MockResponse()
            .setBody("""{"code":803}""")
            .addHeader("Set-Cookie", "MUSIC_U=secret; Path=/; HttpOnly")
            .addHeader("Set-Cookie", "NMTID=token; Path=/"))
        val client = NeteaseLoginClient(client = OkHttpClient(), loginBase = server.url("/").toString().trimEnd('/'))
        assertEquals("MUSIC_U=secret; NMTID=token", client.poll("key").getOrThrow().cookie)
        server.shutdown()
    }
}
