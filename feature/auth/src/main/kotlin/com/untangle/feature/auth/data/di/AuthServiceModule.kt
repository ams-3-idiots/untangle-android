package com.untangle.feature.auth.data.di

import com.untangle.feature.auth.data.remote.service.AuthApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/**
 * Creates the feature-owned [AuthApi] from the shared [Retrofit] core:network provides.
 * Feature Hilt `@Module`s live in the `data/di/` package.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object AuthServiceModule {

    @Provides
    @Singleton
    fun providesAuthApi(retrofit: Retrofit): AuthApi = retrofit.create(AuthApi::class.java)
}
