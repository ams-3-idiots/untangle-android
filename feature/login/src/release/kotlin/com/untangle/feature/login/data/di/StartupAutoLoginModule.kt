package com.untangle.feature.login.data.di

import com.untangle.feature.login.data.repository.StartupAutoLogin
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Release binding: **no auto-login**. The gate always goes to the real Google sign-in.
 *
 * The mirror in `src/debug` binds `DebugStartupAutoLogin` (test-login bypass). Following the
 * core:analytics `@Binds` precedent the binding lives in the build-type source sets — NOT in
 * `src/main` — so exactly one [StartupAutoLogin] exists per variant, and the bypass class (plus
 * its `TEST_KEY`) is absent from the release artifact entirely.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object StartupAutoLoginModule {

    @Provides
    @Singleton
    fun providesStartupAutoLogin(): StartupAutoLogin = StartupAutoLogin { null }
}
