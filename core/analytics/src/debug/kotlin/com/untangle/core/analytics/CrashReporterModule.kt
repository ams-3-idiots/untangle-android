package com.untangle.core.analytics

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Debug build type binding: [StubCrashReporter] (logcat only, no Firebase).
 *
 * This @Binds module deliberately lives in the debug source set. The mirror in
 * src/release binds [FirebaseCrashReporter]. It must NOT also exist in src/main,
 * otherwise each variant would have two competing bindings for [CrashReporter].
 *
 * Kept separate from AnalyticsModule so each seam owns its own binding module
 * (no name clash — this is CrashReporterModule).
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class CrashReporterModule {
    @Binds
    abstract fun bindCrashReporter(impl: StubCrashReporter): CrashReporter
}
