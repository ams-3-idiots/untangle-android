package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import javax.inject.Inject

/**
 * 이름 저장 — **저장 자체가 온보딩 완료 신호**다(feature:login 게이트가 userName Flow를 관찰,
 * 반영되는 순간 앱 콘텐츠로 교체). Repository 없이 datastore를 얇게 감싼다.
 *
 * 확정과 함께 제안을 소비한다 — 확정된 이름이 있는 이상 제안은 쓰일 일이 없다.
 */
internal class SetUserNameUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    suspend operator fun invoke(name: String) {
        userPreferences.setUserName(name.trim())
        userPreferences.setSuggestedName(null)
    }
}
