package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.user.UserPreferencesDataSource
import javax.inject.Inject

/** **저장 자체가 온보딩 완료 신호**다 — 게이트가 userName Flow를 관찰한다(별도 완료 플래그 없음). */
internal class SetUserNameUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    suspend operator fun invoke(name: String) {
        userPreferences.setUserName(name.trim())
        // 두 쓰기는 원자적이지 않다 — 제안 소비 실패가 "이름 저장 실패"로 보고되면 게이트는 이미
        // 넘어갔는데 호출부는 실패 분기를 타 stale 상태가 남는다. 남은 제안은 다음 로그인이 항상
        // 덮어쓴다(부재도 null로 쓴다).
        runCatchingCancellable { userPreferences.setSuggestedName(null) }
    }
}
