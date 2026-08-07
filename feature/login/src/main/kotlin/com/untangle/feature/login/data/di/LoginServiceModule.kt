package com.untangle.feature.login.data.di

import com.untangle.feature.login.data.remote.service.LoginService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object LoginServiceModule {

    @Provides
    @Singleton
    fun providesLoginService(retrofit: Retrofit): LoginService = retrofit.create(LoginService::class.java)
}
