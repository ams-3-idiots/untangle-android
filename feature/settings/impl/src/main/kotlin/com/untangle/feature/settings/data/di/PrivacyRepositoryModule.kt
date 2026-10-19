package com.untangle.feature.settings.data.di

import com.untangle.core.analytics.replay.api.SessionRecordingPreference
import com.untangle.feature.settings.data.repository.PrivacyRepositoryImpl
import com.untangle.feature.settings.domain.repository.PrivacyRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class PrivacyRepositoryModule {

    @Binds
    abstract fun bindPrivacyRepository(impl: PrivacyRepositoryImpl): PrivacyRepository

    @Binds
    abstract fun bindSessionRecordingPreference(impl: PrivacyRepositoryImpl): SessionRecordingPreference
}
