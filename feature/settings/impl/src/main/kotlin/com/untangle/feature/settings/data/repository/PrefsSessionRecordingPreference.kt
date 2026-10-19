package com.untangle.feature.settings.data.repository

import com.untangle.core.analytics.replay.api.SessionRecordingPreference
import com.untangle.feature.settings.data.local.PrivacyPreferencesDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class PrefsSessionRecordingPreference @Inject constructor(
    private val preferences: PrivacyPreferencesDataSource,
) : SessionRecordingPreference {

    override val enabled: Flow<Boolean> = preferences.sessionRecordingEnabled
}
