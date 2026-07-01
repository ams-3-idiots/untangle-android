package com.untangle.core.analytics

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Release build type binding: [FirebaseAnalyticsHelper] (events go to Firebase).
 *
 * This @Binds module deliberately lives in the release source set. The mirror in
 * src/debug binds [StubAnalyticsHelper]. It must NOT also exist in src/main,
 * otherwise each variant would have two competing bindings for [AnalyticsHelper].
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AnalyticsModule {
    @Binds
    abstract fun bindAnalyticsHelper(impl: FirebaseAnalyticsHelper): AnalyticsHelper
}
