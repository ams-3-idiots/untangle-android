package com.untangle.core.network.di

import com.untangle.core.network.NoOpTokenProvider
import com.untangle.core.network.TokenProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Release build type binding: [NoOpTokenProvider] (always unauthenticated).
 *
 * The mirror in `src/debug` binds `DebugTokenProvider` (bootstraps a test-login
 * session). Following the core:analytics `@Binds` precedent, the binding lives in the
 * build-type source sets — NOT in `src/main` — so a single [TokenProvider] binding
 * exists per variant (two competing bindings would fail the Hilt graph).
 *
 * A real auth source (single-flight refresh, token rotation) is out of scope here and
 * tracked separately (#113); consumers override this binding when it lands.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TokenProviderModule {

    @Binds
    @Singleton
    abstract fun bindsTokenProvider(impl: NoOpTokenProvider): TokenProvider
}
