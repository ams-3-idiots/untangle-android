package com.untangle.core.analytics.di

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.event.impl.DebugAnalyticsHelper
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Debug binding: [DebugAnalyticsHelper] (Firebase + logcat mirror). Mirrored in src/release
 * (`FirebaseAnalyticsHelper`); must NOT also exist in src/main, or each variant would carry two
 * competing bindings.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AnalyticsModule {
    @Binds
    abstract fun bindAnalyticsHelper(impl: DebugAnalyticsHelper): AnalyticsHelper
}
