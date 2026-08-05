package com.untangle.core.network.di

import com.untangle.core.network.BuildConfig
import com.untangle.core.network.TokenProvider
import com.untangle.core.network.TokenRefresher
import com.untangle.core.network.interceptor.AuthInterceptor
import com.untangle.core.network.interceptor.AuthSkipStripInterceptor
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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * Provides the shared transport **elements** — the injectable [Retrofit] plus the auth seams
 * [TokenProvider]/[TokenRefresher] (real bindings supplied by `feature:login`; none here).
 * `:core:network` does NOT talk to the server — features own their services/DTOs and unwrap
 * `Response<T>` with `checkResponse` (no CallAdapter). 정본: core/network/CLAUDE.md.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object NetworkModule {

    @Provides
    @Singleton
    fun providesNetworkJson(): Json = Json {
        ignoreUnknownKeys = true
    }

    @Provides
    @Singleton
    fun providesAuthenticator(refresher: TokenRefresher): Authenticator =
        TokenAuthenticator(refresher)

    @Provides
    @Singleton
    fun providesOkHttpCallFactory(
        tokenProvider: TokenProvider,
        authenticator: Authenticator,
    ): Call.Factory = buildUntangleOkHttpClient(tokenProvider, authenticator)

    /**
     * The injectable element features consume. Built with a [Lazy] [Call.Factory] so the
     * (potentially expensive) [OkHttpClient] is only created on the first actual request —
     * keeping it off the main thread.
     */
    @Provides
    @Singleton
    fun providesRetrofit(
        networkJson: Json,
        okhttpCallFactory: Lazy<Call.Factory>,
    ): Retrofit = Retrofit.Builder()
        // BASE_URL already ends in `/api/v1/`, so feature services use relative paths
        // WITHOUT a leading slash — e.g. `@POST("reports")` → `<base>/api/v1/reports`.
        // A leading slash (or repeating `api/v1`) breaks the resolved URL.
        .baseUrl(BuildConfig.BASE_URL)
        .callFactory { okhttpCallFactory.get().newCall(it) }
        .addConverterFactory(
            networkJson.asConverterFactory("application/json".toMediaType()),
        )
        .build()
}

/**
 * Single construction point for the shared OkHttp stack, so tests exercise the very same
 * interceptor order the app ships.
 *
 * Application interceptors (outermost → innermost): Header → Auth → logging.
 * Network interceptor: auth-sentinel stripping.
 */
internal fun buildUntangleOkHttpClient(
    tokenProvider: TokenProvider,
    authenticator: Authenticator,
    loggingLevel: HttpLoggingInterceptor.Level = if (BuildConfig.DEBUG) {
        HttpLoggingInterceptor.Level.BODY
    } else {
        HttpLoggingInterceptor.Level.NONE
    },
): OkHttpClient = OkHttpClient.Builder()
    // AI endpoints run through an upstream LLM and routinely take seconds to tens of
    // seconds; the OkHttp 10s defaults would spuriously time out. Generous read/call
    // ceilings keep long AI calls alive while still bounding a truly stuck request.
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .callTimeout(60, TimeUnit.SECONDS)
    .addInterceptor(HeaderInterceptor())
    .addInterceptor(AuthInterceptor(tokenProvider))
    .addInterceptor(
        HttpLoggingInterceptor().apply { level = loggingLevel },
    )
    // Must be a NETWORK interceptor: it runs below RetryAndFollowUpInterceptor, so the
    // request the authenticator inspects on a 401 still carries AUTH_SKIP_HEADER while the
    // wire request does not. Stripping it as an application interceptor would disarm
    // TokenAuthenticator's recursion guard.
    .addNetworkInterceptor(AuthSkipStripInterceptor())
    // Reactive 401 → single-flight refresh + retry (off the main thread).
    .authenticator(authenticator)
    .build()
