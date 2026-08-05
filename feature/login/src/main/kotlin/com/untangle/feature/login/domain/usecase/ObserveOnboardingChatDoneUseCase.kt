package com.untangle.feature.login.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** `false`면 강제 시트 — 기록은 feature:chat이 시트 진입 시 1회 한다. */
internal class ObserveOnboardingChatDoneUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    operator fun invoke(): Flow<Boolean> = userPreferences.onboardingChatDone
}
