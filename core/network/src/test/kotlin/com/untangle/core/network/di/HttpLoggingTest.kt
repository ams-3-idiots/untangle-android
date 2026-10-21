package com.untangle.core.network.di

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.BuildConfig
import okhttp3.Authenticator
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class HttpLoggingTest {
    private val server = MockWebServer()
    private val captured = mutableListOf<String>()
    private val clients = mutableListOf<OkHttpClient>()
    private val logger = HttpLoggingInterceptor.Logger { captured.add(it) }

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        clients.forEach {
            it.connectionPool.evictAll()
            it.dispatcher.executorService.shutdown()
        }
    }

    @Test
    fun bodyLevelLogsHeadersQueryAndBodiesIncludingSecretsWithoutChangingTraffic() {
        val input = """{"message":"내 할 일을 정리해 줘","refreshToken":"request-refresh","nested":{"password":"request-password"}}"""
        val output = """{"answer":"책상부터 정리해 보세요","accessToken":"response-access","refreshToken":"response-refresh"}"""
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json")
            .setHeader("Set-Cookie", "session=response-cookie").setBody(output))
        val request = Request.Builder().url(server.url("/chat?api_key=query-key"))
            .header("Cookie", "session=request-cookie")
            .post(input.toRequestBody("application/json".toMediaType())).build()

        client(HttpLoggingInterceptor.Level.BODY).newCall(request).execute().use {
            assertThat(it.body?.string()).isEqualTo(output)
            assertThat(it.header("Set-Cookie")).isEqualTo("session=response-cookie")
        }
        val sent = server.takeRequest()
        assertThat(sent.getHeader("Authorization")).isEqualTo("Bearer request-access")
        assertThat(sent.getHeader("Cookie")).isEqualTo("session=request-cookie")
        assertThat(sent.path).contains("api_key=query-key")
        assertThat(sent.body.readUtf8()).isEqualTo(input)

        val logs = captured.joinToString("\n")
        assertThat(logs).contains(input)
        assertThat(logs).contains(output)
        assertThat(logs).contains("Authorization: Bearer request-access")
        assertThat(logs).contains("Cookie: session=request-cookie")
        assertThat(logs).contains("Set-Cookie: session=response-cookie")
        assertThat(logs).contains("api_key=query-key")
        assertThat(logs).contains("<-- 200")
    }

    @Test
    fun noneLevelDoesNotLogAndPreservesRequestAndResponse() {
        val content = """{"message":"wire-only","token":"synthetic-secret"}"""
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(content))
        client(HttpLoggingInterceptor.Level.NONE).newCall(Request.Builder().url(server.url("/chat"))
            .post(content.toRequestBody("application/json".toMediaType())).build()).execute().use {
            assertThat(it.body?.string()).isEqualTo(content)
        }
        assertThat(server.takeRequest().body.readUtf8()).isEqualTo(content)
        assertThat(captured).isEmpty()
    }

    @Test
    fun defaultLevelFollowsBuildType() {
        val client = buildUntangleOkHttpClient(TokenProvider { "request-access" }, Authenticator.NONE,
            httpLogger = logger).also(clients::add)
        val interceptor = client.interceptors.filterIsInstance<HttpLoggingInterceptor>().single()
        assertThat(interceptor.level).isEqualTo(
            if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY else HttpLoggingInterceptor.Level.NONE,
        )
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("{}"))
        client.newCall(Request.Builder().url(server.url("/check")).build()).execute().close()
        assertThat(captured.isNotEmpty()).isEqualTo(BuildConfig.DEBUG)
    }

    private fun client(level: HttpLoggingInterceptor.Level): OkHttpClient = buildUntangleOkHttpClient(
        TokenProvider { "request-access" }, Authenticator.NONE,
        loggingLevel = level, httpLogger = logger,
    ).also(clients::add)
}
