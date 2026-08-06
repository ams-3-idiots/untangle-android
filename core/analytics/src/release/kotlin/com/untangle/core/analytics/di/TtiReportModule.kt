package com.untangle.core.analytics.di

import com.untangle.core.analytics.tti.ReleaseTtiReport
import com.untangle.core.analytics.tti.TtiReport
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class TtiReportModule {
    @Binds
    abstract fun bindTtiReport(impl: ReleaseTtiReport): TtiReport
}
