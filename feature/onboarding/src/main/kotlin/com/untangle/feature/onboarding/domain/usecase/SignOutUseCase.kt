package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.datastore.session.SessionPreferencesDataSource
import javax.inject.Inject

/**
 * 온보딩 이름 화면의 뒤로가기 로그아웃(#129) — 공유 세션 스토어를 직접 비우는 **최소 경로**.
 *
 * feature:login의 `LogoutUseCase`(best-effort 원격 revoke 경유)는 login `internal`이라 여기서
 * 쓸 수 없다(feature↛feature). 대신 feature:settings의 수동 로그아웃 선례(§3-A 로그아웃 seam)를
 * 그대로 따른다: [SessionPreferencesDataSource.clear]만 호출하면 login의 SessionManager가
 * `session` Flow로 감지해 인메모리 스냅샷을 비우고, 게이트가 로그인 화면으로 복귀한다 —
 * 원격 revoke 없는 로컬 clear만으로 충분한 경로다.
 *
 * user prefs(이름)는 비우지 않는다: 이 화면은 이름이 아직 저장되지 않았을 때만 게이트가
 * 렌더하므로(userName == null이 진입 전제) 비울 것이 없다. 이름까지 동반 초기화하는 전체
 * 로그아웃은 feature:settings 소유.
 */
internal class SignOutUseCase @Inject constructor(
    private val sessionPreferences: SessionPreferencesDataSource,
) {
    suspend operator fun invoke() = sessionPreferences.clear()
}
