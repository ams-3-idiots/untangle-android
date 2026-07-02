package com.untangle.core.network.di

import com.untangle.core.network.ApiResultCallAdapterFactory
import com.untangle.core.network.BuildConfig
import com.untangle.core.network.NoOpTokenProvider
import com.untangle.core.network.TokenProvider
import com.untangle.core.network.interceptor.AuthInterceptor
import com.untangle.core.network.interceptor.HeaderInterceptor
import dagger.Binds
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Call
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
 * The public surface leaving this module is: [com.untangle.core.network.ApiResult],
 * [TokenProvider], and the injectable [Retrofit]. Everything else — the OkHttp
 * stack, interceptors, the [ApiResultCallAdapterFactory] and [Json] — stays internal.
 *
 * `:core:network` does NOT talk to the server: features inject the configured
 * [Retrofit], declare their own `@GET ...: ApiResult<FeatureDto>` service + DTOs,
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

    @Provides
    @Singleton
    fun providesOkHttpCallFactory(
        tokenProvider: TokenProvider,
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
        .addCallAdapterFactory(ApiResultCallAdapterFactory())
        .build()
}

/**
 * Binds the default no-op [TokenProvider] so the Hilt graph is satisfiable today.
 * Override this binding when a real auth source exists.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TokenProviderModule {

    @Binds
    @Singleton
    abstract fun bindsTokenProvider(impl: NoOpTokenProvider): TokenProvider
}
