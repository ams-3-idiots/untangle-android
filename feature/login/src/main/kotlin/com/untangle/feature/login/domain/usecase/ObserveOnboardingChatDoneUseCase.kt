package com.untangle.feature.login.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * 게이트가 결합하는 온보딩 챗 완료 스트림(#131) — `false`면 미완료(→ app이 온보딩 챗 시트를
 * 강제 렌더). 완료 기록은 feature:chat이 쓴다(첫 쪼개기 저장 시).
 * [ObserveUserNameUseCase]와 짝을 이루는 게이트 신호용 얇은 래퍼.
 */
internal class ObserveOnboardingChatDoneUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    operator fun invoke(): Flow<Boolean> = userPreferences.onboardingChatDone
}
