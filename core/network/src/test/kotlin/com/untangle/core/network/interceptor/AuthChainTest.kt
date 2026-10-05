package com.untangle.core.network.interceptor

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.authenticator.TokenAuthenticator
import com.untangle.core.network.authenticator.TokenRefresher
import com.untangle.core.network.di.TokenProvider
import com.untangle.core.network.di.buildUntangleOkHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * 여기 불변식은 전부 각 조각이 OkHttp 체인의 **어디서** 도는지에 달려 있다 — sentinel은
 * authenticator가 검사하는 요청엔 남고 서버에 닿는 요청엔 없어야 한다. 그래서 프로덕션 조립
 * 지점([buildUntangleOkHttpClient])으로 만든 클라이언트를 실제 [MockWebServer]에 물린다.
 */
class AuthChainTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    // refresh 호출 자체의 401을 또 refresh하는 재귀가 세션 mutex를 데드락시킨다 —
    // authenticator는 refresher에 닿기조차 하면 안 된다.
    fun `401 on a sentinel-bearing request never triggers a refresh`() {
        val refresher = RecordingRefresher(fresh = "fresh-token")
        enqueueUnauthorized(times = 2)

        val code = client(token = "stale-token", refresher = refresher).execute(
            AUTH_SKIP_HEADER to "true",
        )

        assertThat(refresher.staleTokens).isEmpty()
        assertThat(server.requestCount).isEqualTo(1)
        assertThat(code).isEqualTo(401)
    }

    @Test
    fun `the sentinel never reaches the server`() {
        val refresher = RecordingRefresher(fresh = null)
        server.enqueue(MockResponse().setResponseCode(200))

        client(token = "stale-token", refresher = refresher).execute(AUTH_SKIP_HEADER to "true")

        val recorded = server.takeRequest()
        assertThat(recorded.getHeader(AUTH_SKIP_HEADER)).isNull()
        assertThat(recorded.getHeader("Authorization")).isNull()
    }

    @Test
    // application 인터셉터는 authenticator의 follow-up에 다시 돌지 않는다 — 재시도가 새 토큰을
    // 달고 나가는 건 authenticator가 직접 세울 때뿐이다.
    fun `401 refreshes once and retries with the fresh bearer`() {
        val refresher = RecordingRefresher(fresh = "fresh-token")
        enqueueUnauthorized(times = 1)
        server.enqueue(MockResponse().setResponseCode(200))

        val code = client(token = "stale-token", refresher = refresher).execute()

        assertThat(refresher.staleTokens).containsExactly("stale-token")
        assertThat(server.requestCount).isEqualTo(2)
        assertThat(server.takeRequest().getHeader("Authorization")).isEqualTo("Bearer stale-token")
        assertThat(server.takeRequest().getHeader("Authorization")).isEqualTo("Bearer fresh-token")
        assertThat(code).isEqualTo(200)
    }

    @Test
    // 예상 요청 수보다 401을 하나 더 넣는다 — 가드가 퇴행해 3번째 시도가 나가면 멈추는 대신
    // 응답을 받아 단언이 바로 깨진다.
    fun `a retry that is also 401 gives up instead of refreshing again`() {
        val refresher = RecordingRefresher(fresh = "fresh-token")
        enqueueUnauthorized(times = 3)

        val code = client(token = "stale-token", refresher = refresher).execute()

        assertThat(refresher.staleTokens).hasSize(1)
        assertThat(server.requestCount).isEqualTo(2)
        assertThat(code).isEqualTo(401)
    }

    @Test
    fun `a null from the refresher gives up and surfaces the 401`() {
        val refresher = RecordingRefresher(fresh = null)
        enqueueUnauthorized(times = 2)

        val code = client(token = "stale-token", refresher = refresher).execute()

        assertThat(refresher.staleTokens).containsExactly("stale-token")
        assertThat(server.requestCount).isEqualTo(1)
        assertThat(code).isEqualTo(401)
    }

    @Test
    fun `a null token sends no Authorization header at all`() {
        val refresher = RecordingRefresher(fresh = "fresh-token")
        server.enqueue(MockResponse().setResponseCode(200))

        client(token = null, refresher = refresher).execute()

        assertThat(server.takeRequest().getHeader("Authorization")).isNull()
    }

    private fun client(token: String?, refresher: TokenRefresher): OkHttpClient =
        buildUntangleOkHttpClient(
            tokenProvider = TokenProvider { token },
            authenticator = TokenAuthenticator(refresher),
            loggingLevel = HttpLoggingInterceptor.Level.NONE,
        )

    private fun OkHttpClient.execute(vararg headers: Pair<String, String>): Int {
        val request = Request.Builder()
            .url(server.url("/tasks"))
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()
        return newCall(request).execute().use { it.code }
    }

    private fun enqueueUnauthorized(times: Int) {
        repeat(times) { server.enqueue(MockResponse().setResponseCode(401)) }
    }

    private class RecordingRefresher(private val fresh: String?) : TokenRefresher {
        val staleTokens = mutableListOf<String?>()

        override fun refresh(staleAccessToken: String?): String? {
            staleTokens += staleAccessToken
            return fresh
        }
    }
}
