package com.untangle.core.network.mock

import com.untangle.core.network.di.MockTransport
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.Interceptor

/**
 * Debug build type contribution (TEA-256): puts [MockInterceptor] into the
 * `@MockTransport Set<Interceptor>` seam that `NetworkModule` (main) installs
 * on the shared OkHttp stack.
 *
 * This module deliberately lives in the **debug source set only**. There is no
 * release mirror — unlike the `@Binds` pair of the core:ui jank precedent
 * (TEA-251), the `@Multibinds` empty-set default in `MockSeamModule` (main)
 * *is* the release behavior: no contribution, no mock classes in the release
 * artifact, untouched transport.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object MockTransportModule {

    @Provides
    @IntoSet
    @MockTransport
    fun providesMockInterceptor(
        fixtures: Set<@JvmSuppressWildcards MockFixture>,
    ): Interceptor = MockInterceptor(fixtures)
}
