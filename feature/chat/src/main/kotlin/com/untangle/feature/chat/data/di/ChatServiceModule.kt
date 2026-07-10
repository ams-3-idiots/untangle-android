package com.untangle.feature.chat.data.di

import com.untangle.feature.chat.data.remote.service.ReportService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/**
 * Provides the chat feature's remote service(s) [#91] from the shared, configured [Retrofit]
 * core:network's `NetworkModule` exposes. Feature Hilt `@Module`s live in `data/di/`
 * (api-dto-code-gen §8); the [ReportRemoteDataSource][com.untangle.feature.chat.data.remote.datasource.ReportRemoteDataSource]
 * is an `@Inject` constructor class, so only the service needs a provider.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object ChatServiceModule {

    @Provides
    @Singleton
    fun providesReportService(retrofit: Retrofit): ReportService =
        retrofit.create(ReportService::class.java)
}
