package com.untangle.feature.login.data.di

import com.untangle.feature.login.data.remote.service.DebugTestLoginApi
import com.untangle.feature.login.data.repository.DebugStartupAutoLogin
import com.untangle.feature.login.data.repository.StartupAutoLogin
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import retrofit2.Retrofit
import javax.inject.Singleton

/**
 * Debug binding: [DebugStartupAutoLogin] (test-login bypass, gated by `BuildConfig.AUTH_BYPASS`).
 *
 * The mirror in `src/release` provides a no-op. Binding lives in the build-type source sets so a
 * single [StartupAutoLogin] exists per variant and this class never reaches release.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class StartupAutoLoginModule {

    @Binds
    @Singleton
    abstract fun bindsStartupAutoLogin(impl: DebugStartupAutoLogin): StartupAutoLogin

    companion object {
        /** Built from the shared core:network [Retrofit], like `LoginServiceModule` does for `LoginApi`. */
        @Provides
        @Singleton
        fun providesDebugTestLoginApi(retrofit: Retrofit): DebugTestLoginApi =
            retrofit.create(DebugTestLoginApi::class.java)
    }
}
