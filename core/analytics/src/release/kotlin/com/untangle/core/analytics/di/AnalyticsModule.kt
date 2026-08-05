package com.untangle.core.analytics.di

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.event.impl.FirebaseAnalyticsHelper
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Release binding: [FirebaseAnalyticsHelper] alone — no logcat mirror. Mirrored in src/debug
 * (`DebugAnalyticsHelper`); must NOT also exist in src/main, or each variant would carry two
 * competing bindings.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AnalyticsModule {
    @Binds
    abstract fun bindAnalyticsHelper(impl: FirebaseAnalyticsHelper): AnalyticsHelper
}
