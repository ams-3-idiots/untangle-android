package com.untangle.core.analytics.di

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.crash.impl.FirebaseCrashReporter
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class CrashReporterModule {
    @Binds
    abstract fun bindCrashReporter(impl: FirebaseCrashReporter): CrashReporter
}
