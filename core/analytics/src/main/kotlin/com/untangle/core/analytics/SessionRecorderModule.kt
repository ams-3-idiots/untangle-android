package com.untangle.core.analytics

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class SessionRecorderModule {
    @Binds
    abstract fun bindSessionRecorder(impl: ClaritySessionRecorder): SessionRecorder
}
