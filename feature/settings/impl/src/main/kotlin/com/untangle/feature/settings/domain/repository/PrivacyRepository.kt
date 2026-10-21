package com.untangle.feature.settings.domain.repository

import kotlinx.coroutines.flow.Flow

internal interface PrivacyRepository {
    fun observeSessionRecordingEnabled(): Flow<Boolean>

    suspend fun setSessionRecordingEnabled(enabled: Boolean)
}
