package com.untangle.core.analytics

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Debug binding: [StubCrashReporter]. Mirrored in src/release ([FirebaseCrashReporter]);
 * must NOT also exist in src/main, or each variant would carry two competing bindings.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class CrashReporterModule {
    @Binds
    abstract fun bindCrashReporter(impl: StubCrashReporter): CrashReporter
}
