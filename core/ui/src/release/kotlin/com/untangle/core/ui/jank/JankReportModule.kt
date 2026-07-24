package com.untangle.core.ui.jank

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Release build type binding: [ReleaseJankReport] — no-op seam(원격 sink는 미배선,
 * ReleaseJankReport의 TODO가 추적).
 *
 * This @Binds module deliberately lives in the release source set; the mirror in
 * src/debug binds [DebugJankReport]. It must NOT also exist in src/main, otherwise
 * each variant would have two competing bindings for [JankReport].
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class JankReportModule {
    @Binds
    abstract fun bindJankReport(impl: ReleaseJankReport): JankReport
}
