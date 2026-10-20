package com.untangle.feature.settings.data.repository

import com.untangle.core.analytics.replay.api.SessionRecordingPreference
import com.untangle.feature.settings.data.local.PrivacyPreferencesDataSource
import com.untangle.feature.settings.domain.repository.PrivacyRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** 화면은 [PrivacyRepository]로, Clarity(`core:analytics`)는 [SessionRecordingPreference]로 같은 값을 읽는다. */
internal class PrivacyRepositoryImpl @Inject constructor(
    private val preferences: PrivacyPreferencesDataSource,
) : PrivacyRepository, SessionRecordingPreference {

    override val enabled: Flow<Boolean> get() = preferences.sessionRecordingEnabled

    override fun observeSessionRecordingEnabled(): Flow<Boolean> = preferences.sessionRecordingEnabled

    override suspend fun setSessionRecordingEnabled(enabled: Boolean) =
        preferences.setSessionRecordingEnabled(enabled)
}
