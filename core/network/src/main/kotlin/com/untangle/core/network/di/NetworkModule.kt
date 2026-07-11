package com.untangle.core.network.di

import com.untangle.core.network.BuildConfig
import com.untangle.core.network.TokenProvider
import com.untangle.core.network.TokenRefresher
import com.untangle.core.network.interceptor.AuthInterceptor
import com.untangle.core.network.interceptor.HeaderInterceptor
import com.untangle.core.network.interceptor.TokenAuthenticator
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import javax.inject.Singleton

/**
 * Placeholder base URL for the shared [Retrofit].
 *
 * TODO: Replace with `BuildConfig.BACKEND_URL` (sourced from `local.properties`)
 *  once the backend contract is finalized.
 */
private const val UNTANGLE_BASE_URL = "https://example.com/"

/**
 * Provides the transport **elements** shared across features.
 *
 * The public surface leaving this module is: the injectable [Retrofit], the auth
 * seams [TokenProvider] + [TokenRefresher] (real bindings supplied by `feature:auth`
 * — this module binds no default), the [com.untangle.core.network.checkResponse] unwrap helpers and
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
     * The reactive 401 handler installed on the OkHttp stack. Delegates to the
     * [TokenRefresher] seam (provided by `feature:auth`) to obtain a fresh token
     * and retry the failed request once (see [TokenAuthenticator]).
     */
    @Provides
    @Singleton
    fun providesAuthenticator(refresher: TokenRefresher): Authenticator =
        TokenAuthenticator(refresher)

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
        authenticator: Authenticator,
        @MockTransport mockInterceptors: Set<@JvmSuppressWildcards Interceptor>,
    ): Call.Factory = OkHttpClient.Builder()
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
        // Reactive 401 → single-flight refresh + retry (off the main thread).
        .authenticator(authenticator)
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
        .baseUrl(UNTANGLE_BASE_URL)
        .callFactory { okhttpCallFactory.get().newCall(it) }
        .addConverterFactory(
            networkJson.asConverterFactory("application/json".toMediaType()),
        )
        .build()
}
