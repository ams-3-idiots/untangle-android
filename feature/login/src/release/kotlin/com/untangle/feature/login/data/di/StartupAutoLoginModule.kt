package com.untangle.feature.login.data.di

import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.repository.DevLogin
import com.untangle.feature.login.data.repository.StartupAutoLogin
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Release bindings: **no auto-login and no dev entry point**. The gate always goes to the real
 * Google sign-in, and the login screen renders no dev button ([DevLogin.isAvailable] is `false`).
 *
 * The mirror in `src/debug` binds `DebugStartupAutoLogin` / `DebugDevLogin` (test-login shortcuts).
 * Following the core:analytics `@Binds` precedent the bindings live in the build-type source sets —
 * NOT in `src/main` — so exactly one implementation of each seam exists per variant, and the
 * shortcut classes (plus their `TEST_KEY`) are absent from the release artifact entirely.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object StartupAutoLoginModule {

    @Provides
    @Singleton
    fun providesStartupAutoLogin(): StartupAutoLogin = StartupAutoLogin { null }

    @Provides
    @Singleton
    fun providesDevLogin(): DevLogin = object : DevLogin {
        override val isAvailable: Boolean = false
        override suspend fun attempt(): TokenResponseDto? = null
    }
}
