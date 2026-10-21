package com.untangle.core.analytics.di

import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.attribution.impl.AirbridgeAttributionTracker
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class AttributionTrackerModule {
    @Binds
    abstract fun bindAttributionTracker(impl: AirbridgeAttributionTracker): AttributionTracker
}
