package com.untangle.core.network.di

import com.untangle.core.network.mock.MockFixture
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import okhttp3.Interceptor

/**
 * Declares the two multibound sets of the debug-only mock transport seam
 * (TEA-256) with **empty-set defaults**, so the graph is satisfiable in every
 * variant and with zero contributors:
 *
 *  - `Set<MockFixture>` — features contribute canned responses via
 *    `@Provides @IntoSet` (or `@ElementsIntoSet`) from their `di/` modules
 *    (feature `src/debug` recommended). Consumed only by the debug source
 *    set's `MockInterceptor`; inert data anywhere else.
 *  - `@MockTransport Set<Interceptor>` — the seam [NetworkModule] installs on
 *    the shared OkHttp stack. Populated only by the debug source set
 *    (`MockTransportModule`); empty in release, so release transport is
 *    untouched without any build-type branching in main code.
 *
 * Unlike the core:ui jank precedent (`@Binds` needs a debug **and** a release
 * mirror module), `@Multibinds` needs no release counterpart — absence of the
 * debug contribution *is* the release behavior.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class MockSeamModule {

    /** Feature-contributed mock fixtures. Defaults to empty. */
    @Multibinds
    abstract fun mockFixtures(): Set<MockFixture>

    /** Build-type-contributed mock interceptors. Defaults to empty (release). */
    @Multibinds
    @MockTransport
    abstract fun mockTransportInterceptors(): Set<Interceptor>
}
