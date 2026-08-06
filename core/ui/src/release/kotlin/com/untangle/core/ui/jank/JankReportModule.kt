package com.untangle.core.ui.jank

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

// src/debug에 미러가 있다. src/main에 두면 variant마다 [JankReport] 바인딩이 둘이 된다.
@Module
@InstallIn(SingletonComponent::class)
internal abstract class JankReportModule {
    @Binds
    abstract fun bindJankReport(impl: ReleaseJankReport): JankReport
}
