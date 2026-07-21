package com.untangle.feature.chat.data.di

import com.untangle.feature.chat.data.remote.service.ChatSessionService
import com.untangle.feature.chat.data.remote.service.ReportService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/**
 * Provides the chat feature's remote services ([#91] report, [#120] AI co-planning) from the shared,
 * configured [Retrofit] core:network's `NetworkModule` exposes. Feature Hilt `@Module`s live in
 * `data/di/` (api-dto-code-gen §8); the RemoteDataSources
 * ([ReportRemoteDataSource][com.untangle.feature.chat.data.remote.datasource.ReportRemoteDataSource],
 * [ChatRemoteDataSource][com.untangle.feature.chat.data.remote.datasource.ChatRemoteDataSource]) are
 * `@Inject` constructor classes, so only the services need providers.
 */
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
