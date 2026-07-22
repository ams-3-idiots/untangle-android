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

/**
 * Debug bindings for the two test-login shortcuts:
 * - [StartupAutoLogin] → [DebugStartupAutoLogin] (automatic cold-start bypass, gated by
 *   `BuildConfig.AUTH_BYPASS`).
 * - [DevLogin] → [DebugDevLogin] (manual "개발 계정으로 로그인" button, gated by `BuildConfig.TEST_KEY`
 *   only — the button is its own opt-in).
 *
 * The mirror in `src/release` provides no-ops. Bindings live in the build-type source sets so a
 * single implementation of each seam exists per variant and these classes never reach release.
 */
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
        /** Built from the shared core:network [Retrofit], like `LoginServiceModule` does for `LoginApi`. */
        @Provides
        @Singleton
        fun providesDebugTestLoginApi(retrofit: Retrofit): DebugTestLoginApi =
            retrofit.create(DebugTestLoginApi::class.java)
    }
}
