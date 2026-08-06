package com.untangle.feature.settings.data.di

import com.untangle.core.analytics.replay.api.SessionRecordingPreference
import com.untangle.feature.settings.data.repository.PrefsSessionRecordingPreference
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class SessionRecordingModule {

    @Binds
    abstract fun bindSessionRecordingPreference(
        impl: PrefsSessionRecordingPreference,
    ): SessionRecordingPreference
}
