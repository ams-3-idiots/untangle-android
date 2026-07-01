package com.untangle.core.analytics

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Debug build type binding: [StubAnalyticsHelper] (logcat only, no Firebase).
 *
 * This @Binds module deliberately lives in the debug source set. The mirror in
 * src/release binds [FirebaseAnalyticsHelper]. It must NOT also exist in src/main,
 * otherwise each variant would have two competing bindings for [AnalyticsHelper].
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AnalyticsModule {
    @Binds
    abstract fun bindAnalyticsHelper(impl: StubAnalyticsHelper): AnalyticsHelper
}
