package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import javax.inject.Inject

/**
 * 온보딩에서 입력한 사용자 이름을 로컬 user prefs에 저장한다(#129). 저장 자체가 온보딩 완료
 * 신호다 — feature:login의 게이트가 userName Flow를 관찰하고 있어 저장이 반영되는 순간 앱
 * 콘텐츠로 교체된다. login의 SessionManager가
 * [com.untangle.core.datastore.session.SessionPreferencesDataSource]를 직접 주입하는 선례처럼
 * Repository 없이 datastore를 얇게 감싼다.
 */
internal class SetUserNameUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    suspend operator fun invoke(name: String) = userPreferences.setUserName(name.trim())
}
