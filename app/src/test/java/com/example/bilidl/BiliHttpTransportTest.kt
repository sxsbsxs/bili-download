package com.example.bilidl

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

class BiliHttpTransportTest {
    private lateinit var server: MockWebServer
    private lateinit var transport: BiliHttpTransport

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        transport = BiliHttpTransport(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun getPreservesBilibiliHeadersAndReadsUtf8Response() {
        server.enqueue(MockResponse().setBody("{\"code\":0,\"message\":\"成功\"}"))
        val response = transport.execute(
            url = server.url("/x/web-interface/view").toString(),
            headers = mapOf(
                "User-Agent" to BiliApiRequestPolicy.OKHTTP_USER_AGENT,
                "Referer" to "https://www.bilibili.com/",
                "Cookie" to "SESSDATA=test"
            )
        )
        val request = server.takeRequest()
        assertEquals(200, response.statusCode)
        assertTrue(response.bodyText().contains("成功"))
        assertEquals(BiliApiRequestPolicy.OKHTTP_USER_AGENT, request.getHeader("User-Agent"))
        assertEquals("SESSDATA=test", request.getHeader("Cookie"))
        assertEquals("https://www.bilibili.com/", request.getHeader("Referer"))
    }

    @Test
    fun postPreservesTheAlreadySignedFormBody() {
        server.enqueue(MockResponse().setBody("{\"code\":0}"))
        val signedBody = "appkey=android_hd&ts=1730000000&sign=abc%2B123"
        val response = transport.execute(
            url = server.url("/x/v2/reply/add").toString(),
            method = "POST",
            headers = mapOf("Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8"),
            body = signedBody.toByteArray(Charsets.UTF_8)
        )
        val request = server.takeRequest()
        assertEquals(200, response.statusCode)
        assertEquals("POST", request.method)
        assertEquals(signedBody, request.body.readUtf8())
    }

    @Test
    fun doesNotReplayMutationPostAfterAnAmbiguousDisconnect() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        val error = runCatching {
            transport.execute(
                url = server.url("/x/relation/modify").toString(),
                method = "POST",
                headers = mapOf("Content-Type" to "application/x-www-form-urlencoded"),
                body = "act=1".toByteArray(Charsets.UTF_8)
            )
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun followsRedirectsAndReturnsTheFinalResponse() {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/final"))
        server.enqueue(MockResponse().setBody("final-body"))
        val response = transport.execute(server.url("/redirect").toString())
        assertEquals(200, response.statusCode)
        assertEquals("final-body", response.bodyText())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun preservesHttpErrorStatusAndBodyForApiErrorMapping() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("access denied"))
        val response = transport.execute(server.url("/forbidden").toString())
        assertEquals(403, response.statusCode)
        assertEquals("access denied", response.bodyText())
    }

    @Test
    fun rejectsResponsesAboveTheConfiguredSafetyLimit() {
        server.enqueue(MockResponse().setBody("0123456789"))
        val error = runCatching {
            transport.execute(server.url("/large").toString(), maxBytes = 5L)
        }.exceptionOrNull()
        assertTrue(error is IOException)
        assertTrue(error?.message.orEmpty().contains("安全上限"))
    }
}
