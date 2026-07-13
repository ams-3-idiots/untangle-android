package com.untangle.core.network.di

import com.untangle.core.network.DebugTokenProvider
import com.untangle.core.network.TokenProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Debug build type binding: [DebugTokenProvider], which bootstraps a session against
 * the staging backend's `auth/test-login` using `BuildConfig.TEST_KEY`.
 *
 * The mirror in `src/release` binds `NoOpTokenProvider` (always unauthenticated).
 * Following the core:analytics `@Binds` precedent, this binding lives in the debug
 * source set — NOT in `src/main` — so exactly one [TokenProvider] binding exists per
 * variant (two competing bindings would fail the Hilt graph).
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TokenProviderModule {

    @Binds
    @Singleton
    abstract fun bindsTokenProvider(impl: DebugTokenProvider): TokenProvider
}
