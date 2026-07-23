package com.untangle.core.analytics

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Release binding: [FirebaseAnalyticsHelper]. Mirrored in src/debug ([StubAnalyticsHelper]);
 * must NOT also exist in src/main, or each variant would carry two competing bindings.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AnalyticsModule {
    @Binds
    abstract fun bindAnalyticsHelper(impl: FirebaseAnalyticsHelper): AnalyticsHelper
}
