package com.untangle.core.analytics.tti

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Release binding: [ReleaseTtiReport] — no-op seam(원격 sink는 미배선, ReleaseTtiReport의
 * TODO가 추적). Mirrored in src/debug ([DebugTtiReport]); must NOT also exist in src/main,
 * or each variant would carry two competing bindings for [TtiReport].
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TtiReportModule {
    @Binds
    abstract fun bindTtiReport(impl: ReleaseTtiReport): TtiReport
}
