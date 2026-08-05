package com.untangle.core.network.interceptor

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.AUTH_SKIP_HEADER
import com.untangle.core.network.TokenProvider
import com.untangle.core.network.TokenRefresher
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
 * Pins the 401 handling of the shared OkHttp stack — the guards that keep a failed refresh
 * from refreshing again.
 *
 * The client is built through [buildUntangleOkHttpClient] (the production construction point)
 * and driven against a real [MockWebServer], because every invariant here depends on *where*
 * in the OkHttp chain each piece runs: the sentinel must still be on the request the
 * authenticator inspects, yet absent from the request that reaches the server.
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

    // region auth endpoints (AUTH_SKIP_HEADER)

    @Test
    fun `401 on a sentinel-bearing request never triggers a refresh`() {
        // Refreshing a 401 from the refresh call itself is the recursion that deadlocks the
        // session mutex, so the authenticator must not even reach the refresher.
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
        // Auth endpoints go out unauthenticated as well.
        assertThat(recorded.getHeader("Authorization")).isNull()
    }

    // endregion

    // region ordinary requests

    @Test
    fun `401 refreshes once and retries with the fresh bearer`() {
        // Application interceptors do not re-run on the authenticator's follow-up, so the
        // retry only carries the new token if the authenticator sets it itself.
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
    fun `a retry that is also 401 gives up instead of refreshing again`() {
        // Enqueues one more 401 than the expected number of requests: a third attempt would
        // be served rather than hanging, so the assertion fails fast if the guard regresses.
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

    // endregion

    private fun client(token: String?, refresher: TokenRefresher): OkHttpClient =
        buildUntangleOkHttpClient(
            tokenProvider = TokenProvider { token },
            authenticator = TokenAuthenticator(refresher),
            loggingLevel = HttpLoggingInterceptor.Level.NONE,
        )

    /** Runs one call against the mock server and returns its final response code. */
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
