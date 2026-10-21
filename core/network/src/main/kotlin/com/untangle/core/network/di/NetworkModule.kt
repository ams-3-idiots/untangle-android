package com.untangle.core.network.di

import com.untangle.core.network.BuildConfig
import com.untangle.core.network.authenticator.TokenAuthenticator
import com.untangle.core.network.authenticator.TokenRefresher
import com.untangle.core.network.interceptor.AuthInterceptor
import com.untangle.core.network.interceptor.AuthSkipStripInterceptor
import com.untangle.core.network.interceptor.HeaderInterceptor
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

    /** [Lazy] [Call.Factory] — [OkHttpClient] 생성을 첫 요청까지 미뤄 메인스레드 초기화를 피한다. */
    @Provides
    @Singleton
    fun providesRetrofit(
        networkJson: Json,
        okhttpCallFactory: Lazy<Call.Factory>,
    ): Retrofit = Retrofit.Builder()
        // BASE_URL이 이미 `/api/v1/`로 끝난다 — 피처 service는 **앞슬래시 없는** 상대 경로를 쓴다
        // (`@POST("reports")` → `<base>/api/v1/reports`). 앞슬래시나 `api/v1` 반복은 URL을 깨뜨린다.
        .baseUrl(BuildConfig.BASE_URL)
        .callFactory { okhttpCallFactory.get().newCall(it) }
        .addConverterFactory(
            networkJson.asConverterFactory("application/json".toMediaType()),
        )
        .build()
}

/** 공유 OkHttp 스택의 단일 조립 지점 — 테스트가 앱과 같은 인터셉터 순서를 타게 한다. */
internal fun buildUntangleOkHttpClient(
    tokenProvider: TokenProvider,
    authenticator: Authenticator,
    loggingLevel: HttpLoggingInterceptor.Level = if (BuildConfig.DEBUG) {
        HttpLoggingInterceptor.Level.BODY
    } else {
        HttpLoggingInterceptor.Level.NONE
    },
    httpLogger: HttpLoggingInterceptor.Logger = HttpLoggingInterceptor.Logger.DEFAULT,
): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .callTimeout(60, TimeUnit.SECONDS)
    .addInterceptor(HeaderInterceptor())
    .addInterceptor(AuthInterceptor(tokenProvider))
    .addInterceptor(HttpLoggingInterceptor(httpLogger).apply { level = loggingLevel })
    // NETWORK 인터셉터여야 한다 — `RetryAndFollowUpInterceptor` 아래에서 돌아야 401 시
    // authenticator가 보는 요청엔 AUTH_SKIP_HEADER가 남고 wire 요청에선 사라진다. application
    // 인터셉터 자리면 재귀 가드가 무장 해제된다.
    .addNetworkInterceptor(AuthSkipStripInterceptor())
    .authenticator(authenticator)
    .build()
