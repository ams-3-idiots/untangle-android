package com.untangle.feature.chat.data.di

import com.untangle.feature.chat.data.remote.service.ChatSessionService
import com.untangle.feature.chat.data.remote.service.ReportService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

// RemoteDataSource는 `@Inject` 생성자라 service만 provide하면 된다.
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
}
