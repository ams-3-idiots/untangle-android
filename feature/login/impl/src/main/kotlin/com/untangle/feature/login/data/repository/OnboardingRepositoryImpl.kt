package com.untangle.feature.login.data.repository

import com.untangle.feature.login.data.local.OnboardingPreferencesDataSource
import com.untangle.feature.login.domain.repository.OnboardingRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

internal class OnboardingRepositoryImpl @Inject constructor(
    private val preferences: OnboardingPreferencesDataSource,
) : OnboardingRepository {

    override fun observePendingSince(): Flow<String?> = preferences.pendingSince

    override suspend fun markCompleted() = preferences.markCompleted()
}
