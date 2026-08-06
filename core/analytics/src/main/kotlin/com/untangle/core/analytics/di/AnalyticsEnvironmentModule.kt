package com.untangle.core.analytics.di

import com.untangle.core.analytics.environment.api.AnalyticsEnvironment
import com.untangle.core.analytics.environment.impl.FirebaseAnalyticsEnvironment
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class AnalyticsEnvironmentModule {
    @Binds
    abstract fun bindAnalyticsEnvironment(impl: FirebaseAnalyticsEnvironment): AnalyticsEnvironment
}
