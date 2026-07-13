package com.untangle.core.network

import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug-only [TokenProvider] that bootstraps a session with the staging backend so the
 * app can exercise authenticated endpoints during development.
 *
 * On the first [token] call it performs a **one-shot** synchronous `POST auth/test-login`
 * using `BuildConfig.TEST_KEY` (debug build type only, sourced from local.properties) and
 * caches the returned `accessToken`. Subsequent calls return the cached value.
 *
 * This is intentionally minimal: no refresh, no rotation, no single-flight guarantees
 * beyond a coarse double-checked lock — the full auth seam (refresh / [okhttp3.Authenticator]
 * rotation) is tracked in #113. Release builds bind [NoOpTokenProvider] instead, so none of
 * this — nor `TEST_KEY` — ships in production.
 *
 * ### Threading
 * [token] is invoked by the internal `AuthInterceptor` on OkHttp's background dispatcher,
 * so a blocking network call here is acceptable (debug only). The login is issued through a
 * **separate, interceptor-free** [OkHttpClient] — crucially WITHOUT `AuthInterceptor` — so
 * the login request itself never calls back into [token] (which would recurse infinitely).
 */
@Singleton
internal class DebugTokenProvider @Inject constructor() : TokenProvider {

    @Volatile
    private var cached: String? = null

    override fun token(): String? {
        cached?.let { return it }
        return synchronized(this) {
            // Re-check under the lock: another request thread may have logged in while we waited.
            cached ?: loginBlocking().also { cached = it }
        }
    }

    /**
     * Clears the cached token so the next [token] call re-acquires — a minimal seam for a
     * 401-driven re-login. Proper refresh/rotation is #113; nothing wires this yet.
     */
    fun invalidate() {
        cached = null
    }

    /**
     * Synchronously logs in and returns the `accessToken`, or `null` on any failure
     * (the request then goes out unauthenticated → likely 401, and the next [token] call
     * retries). Never throws.
     */
    private fun loginBlocking(): String? {
        val testKey = BuildConfig.TEST_KEY
        if (testKey.isBlank()) {
            Log.w(TAG, "test-login skipped: TEST_KEY is empty (set it in local.properties)")
            return null
        }
        return try {
            val body = json.encodeToString(
                TestLoginRequest.serializer(),
                TestLoginRequest(testKey = testKey, deviceInfo = "android-debug"),
            )
            val request = Request.Builder()
                .url("${BuildConfig.BASE_URL}auth/test-login")
                .header("Accept", "application/json")
                .post(body.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            loginClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "test-login failed: HTTP ${response.code}")
                    return null
                }
                val payload = response.body?.string()
                if (payload.isNullOrBlank()) {
                    Log.w(TAG, "test-login failed: empty response body")
                    return null
                }
                val accessToken = json
                    .decodeFromString(TestLoginResponse.serializer(), payload)
                    .accessToken
                if (accessToken.isNullOrBlank()) {
                    Log.w(TAG, "test-login failed: no accessToken in response")
                    null
                } else {
                    Log.i(TAG, "test-login succeeded: session acquired")
                    accessToken
                }
            }
        } catch (e: Exception) {
            // Do not log the exception message — it can contain request/response detail.
            Log.w(TAG, "test-login error: ${e.javaClass.simpleName}")
            null
        }
    }

    private companion object {
        const val TAG = "UntangleAuth"
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        val json = Json { ignoreUnknownKeys = true }

        /** Interceptor-free client — no AuthInterceptor, so login never recurses into token(). */
        val loginClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

/** Request body for `POST auth/test-login`. Debug bootstrap only. */
@Serializable
private data class TestLoginRequest(
    val testKey: String,
    val deviceInfo: String,
)

/** Defensive projection of the test-login response — only [accessToken] is consumed. */
@Serializable
private data class TestLoginResponse(
    val accessToken: String? = null,
)
