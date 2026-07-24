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
 * Release bindings: **no auto-login, no dev entry point** — the real Google sign-in is the only
 * way in. Bindings live in the build-type source sets (NOT `src/main`) so the debug shortcut
 * classes (plus `TEST_KEY`) are absent from the release artifact entirely.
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
