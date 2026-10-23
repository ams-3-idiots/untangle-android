package com.untangle.feature.chat.data.di

import com.untangle.feature.chat.data.remote.service.ChatSessionService
import com.untangle.feature.chat.data.remote.service.ReportService
import com.untangle.feature.chat.data.remote.service.TangleService
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.Call
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * 탱글 채팅은 백엔드가 응답을 최대 100초 기다린다(탱글 한도 90초 + 저장). 공유 클라이언트의 읽기·호출 제한(60초)으로는
 * 정상 응답도 끊기므로, 같은 인터셉터 스택에 제한만 늘린 클라이언트를 쓴다(앱 권장 대기 110초).
 */
private const val TANGLE_READ_TIMEOUT_SECONDS = 110L
private const val TANGLE_CALL_TIMEOUT_SECONDS = 115L

@Module
@InstallIn(SingletonComponent::class)
internal object ChatServiceModule {

    @Provides
    @Singleton
    fun providesReportService(retrofit: Retrofit): ReportService =
        retrofit.create(ReportService::class.java)

    @Provides
    @Singleton
    fun providesChatSessionService(retrofit: Retrofit): ChatSessionService =
        retrofit.create(ChatSessionService::class.java)

    /** 클라이언트 생성은 공유 클라이언트처럼 첫 요청까지 미룬다 — 메인스레드 초기화를 피한다. */
    @Provides
    @Singleton
    fun providesTangleService(retrofit: Retrofit, callFactory: Lazy<Call.Factory>): TangleService {
        val tangleClient by lazy {
            when (val shared = callFactory.get()) {
                is OkHttpClient -> shared.newBuilder()
                    .readTimeout(TANGLE_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .callTimeout(TANGLE_CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .build()
                else -> shared
            }
        }
        return retrofit.newBuilder()
            .callFactory { request -> tangleClient.newCall(request) }
            .build()
            .create(TangleService::class.java)
    }
}
