package com.untangle.core.analytics.di

import com.untangle.core.analytics.tti.DebugTtiReport
import com.untangle.core.analytics.tti.TtiReport
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Debug binding: [DebugTtiReport] (one-line logcat summaries, no remote). Mirrored in
 * src/release (`ReleaseTtiReport`); must NOT also exist in src/main, or each variant would
 * carry two competing bindings for [TtiReport].
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TtiReportModule {
    @Binds
    abstract fun bindTtiReport(impl: DebugTtiReport): TtiReport
}
