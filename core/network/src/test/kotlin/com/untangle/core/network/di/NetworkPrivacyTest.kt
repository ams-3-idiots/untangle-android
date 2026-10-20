package com.untangle.core.network.di

import com.google.common.truth.Truth.assertThat
import okhttp3.Authenticator
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Test
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger

class NetworkPrivacyTest {
    @Test
    fun requestsAndResponsesDoNotLogTokensOrPrivateContent() {
        val access = "synthetic-access-token"
        val refresh = "synthetic-refresh-token"
        val message = "synthetic-private-chat"
        val captured = mutableListOf<String>()
        val logger = Logger.getLogger("okhttp3.OkHttpClient")
        val previousLevel = logger.level
        val handler = object : Handler() {
            override fun publish(record: LogRecord) { captured.add(record.message) }
            override fun flush() = Unit
            override fun close() = Unit
        }
        logger.addHandler(handler)
        logger.level = Level.ALL
        val client = buildUntangleOkHttpClient(TokenProvider { access }, Authenticator.NONE)
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json")
                .setBody("{\"refreshToken\":\"$refresh\"}"))
            val request = Request.Builder().url(server.url("/chat"))
                .post("{\"message\":\"$message\"}".toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { response ->
                assertThat(response.code).isEqualTo(200)
                assertThat(response.body?.string()).contains(refresh)
            }
            val sent = server.takeRequest()
            assertThat(sent.getHeader("Authorization")).isEqualTo("Bearer $access")
            assertThat(sent.body.readUtf8()).contains(message)
            val logs = captured.joinToString("\n")
            assertThat(logs).doesNotContain(access)
            assertThat(logs).doesNotContain(refresh)
            assertThat(logs).doesNotContain(message)
        } finally {
            server.shutdown()
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
            logger.removeHandler(handler)
            logger.level = previousLevel
        }
    }
}
