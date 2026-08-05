package com.untangle.feature.login.data.di

import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import com.untangle.feature.login.data.repository.DebugDevLogin
import com.untangle.feature.login.data.repository.DebugStartupAutoLogin
import com.untangle.feature.login.data.repository.DevLogin
import com.untangle.feature.login.data.repository.StartupAutoLogin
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
    abstract fun bindsStartupAutoLogin(impl: DebugStartupAutoLogin): StartupAutoLogin

    @Binds
    @Singleton
    abstract fun bindsDevLogin(impl: DebugDevLogin): DevLogin

    companion object {
        @Provides
        @Singleton
        fun providesDebugTestLoginApi(retrofit: Retrofit): DebugTestLoginApi =
            retrofit.create(DebugTestLoginApi::class.java)
    }
}
