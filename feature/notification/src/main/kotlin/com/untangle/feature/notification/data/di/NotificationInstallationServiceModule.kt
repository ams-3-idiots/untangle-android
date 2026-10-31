package com.untangle.feature.notification.data.di

import com.untangle.feature.notification.data.remote.service.NotificationInstallationService
import com.untangle.feature.notification.data.remote.service.NotificationPreferenceService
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
    fun providesNotificationPreferenceService(retrofit: Retrofit): NotificationPreferenceService =
        retrofit.create(NotificationPreferenceService::class.java)
}
