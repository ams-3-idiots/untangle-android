package com.untangle.feature.notification.data.di

import com.untangle.feature.notification.data.remote.service.EngagementEventService
import com.untangle.feature.notification.data.remote.service.NotificationInstallationService
import com.untangle.feature.notification.data.remote.service.NotificationAccountService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object NotificationInstallationServiceModule {

    @Provides
    @Singleton
    fun providesNotificationInstallationService(retrofit: Retrofit): NotificationInstallationService =
        retrofit.create(NotificationInstallationService::class.java)

    @Provides
    @Singleton
    fun providesNotificationAccountService(retrofit: Retrofit): NotificationAccountService =
        retrofit.create(NotificationAccountService::class.java)

    @Provides
    @Singleton
    fun providesEngagementEventService(retrofit: Retrofit): EngagementEventService =
        retrofit.create(EngagementEventService::class.java)
}
