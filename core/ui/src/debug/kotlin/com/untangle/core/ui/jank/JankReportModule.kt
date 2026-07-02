package com.untangle.core.ui.jank

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Debug build type binding: [DebugJankReport] (one-line logcat summaries, no remote).
 *
 * This @Binds module deliberately lives in the debug source set. The mirror in
 * src/release binds [ReleaseJankReport]. It must NOT also exist in src/main,
 * otherwise each variant would have two competing bindings for [JankReport].
 * (Same shape as core:analytics' AnalyticsModule split.)
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class JankReportModule {
    @Binds
    abstract fun bindJankReport(impl: DebugJankReport): JankReport
}
