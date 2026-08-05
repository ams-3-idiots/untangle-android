package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.datastore.session.SessionPreferencesDataSource
import javax.inject.Inject

/**
 * 세션 스토어를 직접 비운다 — login `LogoutUseCase`는 internal이라 feature↛feature상 쓸 수 없다.
 * clear만 하면 login SessionManager가 관찰로 감지해 게이트가 로그인 화면으로 복귀한다.
 *
 * user prefs(이름)는 비우지 않는다 — 이 화면은 userName == null일 때만 렌더되어 비울 것이 없다.
 */
internal class SignOutUseCase @Inject constructor(
    private val sessionPreferences: SessionPreferencesDataSource,
) {
    suspend operator fun invoke() = sessionPreferences.clear()
}
