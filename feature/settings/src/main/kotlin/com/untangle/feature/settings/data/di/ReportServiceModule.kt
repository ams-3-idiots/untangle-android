package com.untangle.feature.settings.data.di

import com.untangle.feature.settings.data.remote.service.ReportService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/** Creates the feature-owned [ReportService] from the shared [Retrofit] core:network provides. */
@Module
@InstallIn(SingletonComponent::class)
internal object ReportServiceModule {

    @Provides
    @Singleton
    fun providesReportService(retrofit: Retrofit): ReportService =
        retrofit.create(ReportService::class.java)
}
