package com.untangle.core.ui.jank

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Release build type binding: [ReleaseJankReport] (no-op seam; remote upload TODO).
 *
 * This @Binds module deliberately lives in the release source set. The mirror in
 * src/debug binds [DebugJankReport]. It must NOT also exist in src/main,
 * otherwise each variant would have two competing bindings for [JankReport].
 * (Same shape as core:analytics' AnalyticsModule split.)
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class JankReportModule {
    @Binds
    abstract fun bindJankReport(impl: ReleaseJankReport): JankReport
}
