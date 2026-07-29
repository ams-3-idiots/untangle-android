package com.untangle.core.analytics.tti

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Release binding: [ReleaseTtiReport] — Firebase Performance custom traces. Mirrored in
 * src/debug ([DebugTtiReport]); must NOT also exist in src/main, or each variant would
 * carry two competing bindings for [TtiReport].
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TtiReportModule {
    @Binds
    abstract fun bindTtiReport(impl: ReleaseTtiReport): TtiReport
}
