package com.untangle.core.network.mock

import android.util.Log
import com.untangle.core.network.error.HttpResponseStatus
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * Debug-source-set-only fake server (TEA-256): serves registered [MockFixture]s
 * from the shared OkHttp stack so the whole TEA-250 pipeline — feature service
 * `Response<Dto>` → `checkResponse` → `runCatching` translation — runs for real
 * without a backend. This class does not exist in release builds.
 *
 * ### Behavior
 *  - **Match** (fixture with same method, case-insensitive, + same encoded path,
 *    query excluded): waits [MockFixture.delayMillis] (latency simulation; OkHttp
 *    executes interceptors off the main thread, so blocking here is fine), then
 *    returns a fabricated [Response] with the fixture's status code and
 *    `Content-Type: application/json` body. The real network is never touched.
 *  - **Miss**: `chain.proceed(request)` — the request goes to the real network.
 *    With the placeholder baseUrl (`https://example.com/`) that attempt fails,
 *    so during the mock-only phase every exercised endpoint needs a fixture.
 *
 * Every decision is logged in one line under the `UntangleMock` tag — the logs
 * are the teaching aid: filter logcat by `UntangleMock` (+ `okhttp` for the
 * full logged exchange) to watch the pipeline run.
 *
 * ### Position in the chain (decided here, wired in NetworkModule)
 * Installed as the **innermost application interceptor** — after
 * Header/Auth/logging:
 *  - after Header/Auth → the fixture serves the exact fully-decorated request a
 *    real server would receive (Accept/Authorization already applied), keeping
 *    the rehearsal honest;
 *  - inside HttpLoggingInterceptor → the logger wraps the mock, so mocked
 *    exchanges are printed exactly like real ones (`--> GET /todos` /
 *    `<-- 200 ... /todos` + body). If the mock sat *outside* logging, a matched
 *    request would short-circuit before ever reaching the logger and nothing
 *    would be printed — defeating the point of TEA-256.
 */
internal class MockInterceptor(
    private val fixtures: Set<MockFixture>,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val method = request.method
        val path = request.url.encodedPath

        val fixture = fixtures.firstOrNull {
            it.method.equals(method, ignoreCase = true) && it.path == path
        }

        if (fixture == null) {
            Log.d(TAG, "MISS $method $path -> no fixture (of ${fixtures.size}), proceeding to real network")
            return chain.proceed(request)
        }

        Log.d(TAG, "HIT  $method $path -> ${fixture.statusCode} after ${fixture.delayMillis}ms (mocked, network skipped)")
        if (fixture.delayMillis > 0) {
            Thread.sleep(fixture.delayMillis)
        }
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(fixture.statusCode)
            .message(HttpResponseStatus.create(fixture.statusCode).msg)
            .header("Content-Type", "application/json")
            .body(fixture.bodyJson.toResponseBody("application/json".toMediaType()))
            .build()
    }

    private companion object {
        const val TAG = "UntangleMock"
    }
}
