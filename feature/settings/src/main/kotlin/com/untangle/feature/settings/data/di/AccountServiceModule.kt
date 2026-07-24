package com.untangle.feature.settings.data.di

import com.untangle.feature.settings.data.remote.service.AccountService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/** Creates the feature-owned [AccountService] from the shared [Retrofit] core:network provides. */
@Module
@InstallIn(SingletonComponent::class)
internal object AccountServiceModule {

    @Provides
    @Singleton
    fun providesAccountService(retrofit: Retrofit): AccountService =
        retrofit.create(AccountService::class.java)
}
