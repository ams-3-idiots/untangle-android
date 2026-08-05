package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.datastore.session.SessionPreferencesDataSource
import javax.inject.Inject

/**
 * 이름 저장이 반복 실패할 때의 **탈출구** — 세션 스토어를 직접 비우는 최소 경로(§3-A seam;
 * login `LogoutUseCase`는 internal이라 feature↛feature상 못 쓴다). clear만 하면 login
 * SessionManager가 관찰로 감지해 게이트가 로그인 화면으로 복귀한다.
 *
 * user prefs(이름)는 비우지 않는다 — 이 화면은 이름 미저장 상태에서만 렌더되므로(userName == null이
 * 진입 전제) 비울 것이 없다. 전체 로그아웃은 feature:settings 소유.
 */
internal class SignOutUseCase @Inject constructor(
    private val sessionPreferences: SessionPreferencesDataSource,
) {
    suspend operator fun invoke() = sessionPreferences.clear()
}
