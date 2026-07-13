package com.untangle.core.network.di

import com.untangle.core.network.BuildConfig
import com.untangle.core.network.TokenProvider
import com.untangle.core.network.interceptor.AuthInterceptor
import com.untangle.core.network.interceptor.HeaderInterceptor
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * Provides the transport **elements** shared across features.
 *
 * The public surface leaving this module is: the injectable [Retrofit],
 * [TokenProvider], the [com.untangle.core.network.checkResponse] unwrap helpers and
 * the `error/` package ([com.untangle.core.network.error.HttpResponseException],
 * [com.untangle.core.network.error.HttpResponseStatus],
 * [com.untangle.core.network.error.HttpErrorType] + error parser) and the
 * debug-only [com.untangle.core.network.mock.MockFixture] registration seam
 * (TEA-256 — a development aid, not a product contract). Everything else —
 * the OkHttp stack, interceptors and [Json] — stays internal.
 *
 * There is **no CallAdapter** in this stack (TEA-250): features declare their
 * services as `suspend fun ...: Response<FeatureDto>` and unwrap each call with
 * `checkResponse(...)`, which throws `HttpResponseException` on non-2xx. Transport
 * failures ([java.io.IOException]) propagate as standard exceptions from the call.
 *
 * `:core:network` does NOT talk to the server: features inject the configured
 * [Retrofit], declare their own `@GET ...: Response<FeatureDto>` service + DTOs,
 * and own their server comms in their `data/`.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object NetworkModule {

    @Provides
    @Singleton
    fun providesNetworkJson(): Json = Json {
        ignoreUnknownKeys = true
    }

    /**
     * Application interceptor order (outermost → innermost):
     * Header → Auth → logging → [mockInterceptors].
     *
     * The mock seam (TEA-256) is installed **last = innermost** on purpose:
     *  - after Header/Auth, so a mocked exchange carries the exact final request
     *    a real server would receive (Accept/Authorization already applied);
     *  - inside HttpLoggingInterceptor, so the logger wraps the mock and prints
     *    mocked exchanges exactly like real ones — placed outside logging, a
     *    matched request would short-circuit before reaching the logger and
     *    nothing would be logged.
     *
     * [mockInterceptors] is the `@MockTransport` multibound set: contributed only
     * by the debug source set (`MockInterceptor` serving feature-registered
     * `MockFixture`s), **empty in release** via the `@Multibinds` default — this
     * method stays free of build-type branching and mock class references.
     */
    @Provides
    @Singleton
    fun providesOkHttpCallFactory(
        tokenProvider: TokenProvider,
        @MockTransport mockInterceptors: Set<@JvmSuppressWildcards Interceptor>,
    ): Call.Factory = OkHttpClient.Builder()
        // AI endpoints (classify/refine/split/prioritize) run through an upstream LLM and
        // routinely take several seconds to tens of seconds; the OkHttp 10s defaults would
        // spuriously time out. Generous read/call ceilings keep long AI calls alive while
        // still bounding a truly stuck request.
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        // Common headers for every backend request.
        .addInterceptor(HeaderInterceptor())
        // Attaches `Authorization: Bearer <token>` when TokenProvider yields one.
        .addInterceptor(AuthInterceptor(tokenProvider))
        // Body logging in debug only.
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BODY
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            },
        )
        // Debug-only mock seam (empty set in release) — see KDoc above for order.
        .apply { mockInterceptors.forEach(::addInterceptor) }
        .build()

    /**
     * The injectable element features consume. Built with a [Lazy] [Call.Factory]
     * so the (potentially expensive) [OkHttpClient] is only created on the first
     * actual request — keeping it off the main thread.
     */
    @Provides
    @Singleton
    fun providesRetrofit(
        networkJson: Json,
        okhttpCallFactory: Lazy<Call.Factory>,
    ): Retrofit = Retrofit.Builder()
        // BASE_URL ends in `/api/v1/` (sourced from local.properties, see build.gradle.kts),
        // so feature services use relative paths WITHOUT a leading slash — e.g.
        // `@POST("reports")` resolves to `<base>/api/v1/reports`.
        .baseUrl(BuildConfig.BASE_URL)
        .callFactory { okhttpCallFactory.get().newCall(it) }
        .addConverterFactory(
            networkJson.asConverterFactory("application/json".toMediaType()),
        )
        .build()
}
