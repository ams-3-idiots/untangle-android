package com.untangle.feature.login.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** 게이트의 온보딩 챗 신호 — `false`면 강제 시트. **기록**은 feature:chat 소유(시트 진입 시 1회). */
internal class ObserveOnboardingChatDoneUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    operator fun invoke(): Flow<Boolean> = userPreferences.onboardingChatDone
}
