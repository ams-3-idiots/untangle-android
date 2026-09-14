package com.untangle.feature.onboarding.data.di

import com.untangle.feature.onboarding.data.remote.service.ChatSessionService
import com.untangle.feature.onboarding.data.remote.service.ReportService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object OnboardingServiceModule {

    @Provides
    @Singleton
    fun providesReportService(retrofit: Retrofit): ReportService =
        retrofit.create(ReportService::class.java)

    @Provides
    @Singleton
    fun providesChatSessionService(retrofit: Retrofit): ChatSessionService =
        retrofit.create(ChatSessionService::class.java)
}
