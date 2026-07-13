package com.untangle.core.analytics

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Release build type binding: [FirebaseCrashReporter] (non-fatals go to Firebase).
 *
 * This @Binds module deliberately lives in the release source set. The mirror in
 * src/debug binds [StubCrashReporter]. It must NOT also exist in src/main,
 * otherwise each variant would have two competing bindings for [CrashReporter].
 *
 * Kept separate from AnalyticsModule so each seam owns its own binding module
 * (no name clash — this is CrashReporterModule).
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class CrashReporterModule {
    @Binds
    abstract fun bindCrashReporter(impl: FirebaseCrashReporter): CrashReporter
}
