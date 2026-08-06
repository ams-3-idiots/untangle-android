package com.untangle.feature.settings.data.repository

import com.untangle.core.analytics.replay.api.SessionRecordingPreference
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class PrefsSessionRecordingPreference @Inject constructor(
    private val preferences: SettingsPreferencesDataSource,
) : SessionRecordingPreference {

    override val enabled: Flow<Boolean> = preferences.sessionRecordingEnabled
}
