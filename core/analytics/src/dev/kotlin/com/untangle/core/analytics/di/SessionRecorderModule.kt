package com.untangle.core.analytics.di

import com.untangle.core.analytics.replay.api.SessionRecorder
import com.untangle.core.analytics.replay.impl.StubSessionRecorder
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class SessionRecorderModule {
    @Binds
    abstract fun bindSessionRecorder(impl: StubSessionRecorder): SessionRecorder
}
