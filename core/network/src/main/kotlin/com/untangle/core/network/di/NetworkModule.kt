package com.untangle.core.network.di

import com.untangle.core.network.BuildConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import javax.inject.Singleton

/**
 * Provides the transport primitives shared across the module.
 *
 * Deliberately exposes ONLY [Json] and [Call.Factory]. Neither `Retrofit` nor
 * `OkHttpClient` is provided to the graph — Retrofit is built inside
 * [com.untangle.core.network.retrofit.RetrofitUntangleNetwork], keeping the DI
 * surface minimal and the wiring NIA-style.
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
    fun okHttpCallFactory(): Call.Factory = OkHttpClient.Builder()
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) {
                    HttpLoggingInterceptor.Level.BODY
                } else {
                    HttpLoggingInterceptor.Level.NONE
                }
            },
        )
        // TODO: Add the Auth interceptor once the serverless auth scheme is defined.
        .build()
}
