package com.untangle.feature.login.data.di

import com.untangle.feature.login.data.remote.service.LoginApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/**
 * Creates the feature-owned [LoginApi] from the shared [Retrofit] core:network provides.
 * Feature Hilt `@Module`s live in the `data/di/` package.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object LoginServiceModule {

    @Provides
    @Singleton
    fun providesAuthApi(retrofit: Retrofit): LoginApi = retrofit.create(LoginApi::class.java)
}
