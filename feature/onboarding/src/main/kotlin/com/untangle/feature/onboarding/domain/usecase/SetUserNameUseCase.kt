package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import javax.inject.Inject

/** **저장 자체가 온보딩 완료 신호**다 — 게이트가 userName Flow를 관찰한다(별도 완료 플래그 없음). */
internal class SetUserNameUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    suspend operator fun invoke(name: String) {
        userPreferences.setUserName(name.trim())
    }
}
