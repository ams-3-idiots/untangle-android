package com.untangle.core.analytics.di

import com.untangle.core.analytics.BuildConfig
import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.attribution.impl.AirbridgeAttributionTracker
import com.untangle.core.analytics.attribution.impl.StubAttributionTracker
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider

@Module
@InstallIn(SingletonComponent::class)
internal object AttributionTrackerModule {
    // dev 서버를 바라보는 prodRelease는 Stub — 판정은 build.gradle.kts의 AIRBRIDGE_ENABLED.
    @Provides
    fun provideAttributionTracker(
        airbridge: Provider<AirbridgeAttributionTracker>,
        stub: Provider<StubAttributionTracker>,
    ): AttributionTracker = if (BuildConfig.AIRBRIDGE_ENABLED) airbridge.get() else stub.get()
}
