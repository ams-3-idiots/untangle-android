package com.untangle.feature.settings.data.di

import com.untangle.feature.settings.data.remote.service.AccountService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/**
 * Creates this feature's [AccountService] from the shared [Retrofit] that core:network's
 * NetworkModule provides (api-dto-code-gen §8). The RemoteDataSource is a plain
 * `@Inject constructor` class, so it needs no provider here.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object AccountServiceModule {

    @Provides
    @Singleton
    fun providesAccountService(retrofit: Retrofit): AccountService =
        retrofit.create(AccountService::class.java)
}
