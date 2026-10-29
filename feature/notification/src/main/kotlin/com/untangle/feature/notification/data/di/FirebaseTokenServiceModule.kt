package com.untangle.feature.notification.data.di

import com.untangle.feature.notification.data.remote.service.FirebaseTokenService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object FirebaseTokenServiceModule {

    @Provides
    @Singleton
    fun providesFirebaseTokenService(retrofit: Retrofit): FirebaseTokenService =
        retrofit.create(FirebaseTokenService::class.java)
}
