package com.untangle.feature.settings.data.repository

import com.untangle.feature.settings.data.local.PrivacyPreferencesDataSource
import com.untangle.feature.settings.domain.repository.PrivacyRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

internal class PrivacyRepositoryImpl @Inject constructor(
    private val preferences: PrivacyPreferencesDataSource,
) : PrivacyRepository {

    override fun observeSessionRecordingEnabled(): Flow<Boolean> = preferences.sessionRecordingEnabled

    override suspend fun setSessionRecordingEnabled(enabled: Boolean) =
        preferences.setSessionRecordingEnabled(enabled)
}
