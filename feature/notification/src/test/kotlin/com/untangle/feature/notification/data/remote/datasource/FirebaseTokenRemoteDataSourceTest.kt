package com.untangle.feature.notification.data.remote.datasource

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.notification.data.remote.service.FirebaseTokenService
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class FirebaseTokenRemoteDataSourceTest {

    private lateinit var server: MockWebServer
    private lateinit var dataSource: FirebaseTokenRemoteDataSource

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(Json.asConverterFactory("application/json".toMediaType()))
            .build()
        dataSource = FirebaseTokenRemoteDataSource(retrofit.create(FirebaseTokenService::class.java))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `토큰과 허용 값과 플랫폼과 시간대를 PUT 본문으로 보내고 204 에 끝난다`() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))

        dataSource.putFirebaseToken("fcm-token", enabled = false, timezone = "Asia/Seoul")

        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("PUT")
        assertThat(request.path).isEqualTo("/api/v1/devices/push-token")
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertThat(body["token"]?.jsonPrimitive?.content).isEqualTo("fcm-token")
        assertThat(body["enabled"]?.jsonPrimitive?.content).isEqualTo("false")
        assertThat(body["platform"]?.jsonPrimitive?.content).isEqualTo("android")
        assertThat(body["timezone"]?.jsonPrimitive?.content).isEqualTo("Asia/Seoul")
    }

    @Test
    fun `비2xx 응답은 HttpResponseException 으로 던진다`() {
        server.enqueue(MockResponse().setResponseCode(500))

        assertThrows(HttpResponseException::class.java) {
            runBlocking { dataSource.putFirebaseToken("fcm-token", enabled = true, timezone = "UTC") }
        }
    }
}
