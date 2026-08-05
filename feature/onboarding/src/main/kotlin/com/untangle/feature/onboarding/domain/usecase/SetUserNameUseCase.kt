package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.common.result.runCatchingCancellable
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
        // 두 쓰기는 원자적이지 않다 — 제안 소비 실패가 "이름 저장 실패"로 보고되면 게이트는
        // 이미 넘어갔는데 호출부는 실패 분기를 타 stale 상태가 남는다. 남은 제안은 해롭지 않다:
        // 다음 로그인이 항상 덮어쓰고(부재도 null로 쓴다), 읽는 곳은 이름 미저장 화면뿐이다.
        runCatchingCancellable { userPreferences.setSuggestedName(null) }
    }
}
