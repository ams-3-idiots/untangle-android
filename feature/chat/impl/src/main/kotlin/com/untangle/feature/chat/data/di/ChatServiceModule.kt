package com.untangle.feature.chat.data.di

import com.untangle.feature.chat.data.remote.service.ChatSessionService
import com.untangle.feature.chat.data.remote.service.ReportService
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

@Module
@InstallIn(SingletonComponent::class)
internal object ChatServiceModule {

    @Provides
    @Singleton
    fun providesReportService(retrofit: Retrofit): ReportService =
        retrofit.create(ReportService::class.java)

    /** 공유 클라이언트처럼 생성은 첫 요청까지 미룬다 — 메인스레드 초기화를 피한다. */
    @Provides
    @Singleton
    fun providesChatSessionService(retrofit: Retrofit, callFactory: Lazy<Call.Factory>): ChatSessionService {
        val client by lazy { chatHttpClient(callFactory.get() as OkHttpClient) }
        return retrofit.newBuilder()
            .callFactory { client.newCall(it) }
            .build()
            .create(ChatSessionService::class.java)
    }
}

/**
 *  TODo 여기만 100초인 이유가 뭐야? 다른곳은 다르니? 원래 정책은 뭔데?
 *  AI 턴은 한 번에 최대 100초다. 공유 클라이언트의 60초 call 제한은 `SocketTimeoutException`이 아닌
 * `InterruptedIOException`을 던져 `callAi`가 재시도하지 않고 바로 실패한다. 인터셉터·인증은 공유 클라이언트 그대로다.
 */
internal fun chatHttpClient(shared: OkHttpClient): OkHttpClient = shared.newBuilder()
    .readTimeout(110, TimeUnit.SECONDS)
    .callTimeout(115, TimeUnit.SECONDS)
    .build()
