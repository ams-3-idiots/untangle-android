package com.untangle.feature.login.data.di

import com.untangle.core.auth.api.StartupAuthBootstrap
import com.untangle.feature.login.data.remote.service.DebugTestLoginService
import com.untangle.feature.login.data.repository.DebugDevLogin
import com.untangle.feature.login.data.repository.DebugStartupAutoLogin
import com.untangle.feature.login.data.repository.DevLogin
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/** `src/release` 미러가 no-op을 제공한다 — variant마다 각 seam의 구현이 정확히 하나다. */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class StartupAutoLoginModule {

    @Binds
    @Singleton
    abstract fun bindsStartupAuthBootstrap(impl: DebugStartupAutoLogin): StartupAuthBootstrap

    @Binds
    @Singleton
    abstract fun bindsDevLogin(impl: DebugDevLogin): DevLogin

    companion object {
        @Provides
        @Singleton
        fun providesDebugTestLoginService(retrofit: Retrofit): DebugTestLoginService =
            retrofit.create(DebugTestLoginService::class.java)
    }
}
