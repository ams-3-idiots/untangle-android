package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.auth.TokenManager
import javax.inject.Inject

/**
 * 저장이 반복 실패할 때의 탈출구. **설정 로그아웃과 같은 경로를 쓴다** — 로컬만 비우면 같은 제품
 * 동작인데 진입점에 따라 서버 세션이 남고 안 남고가 갈리고, 남은 세션은 유효기간 180일짜리 refresh
 * 토큰이라 기기를 잃었을 때 앱 안에서 끊을 방법이 없다.
 *
 * 이 화면은 `userName == null`일 때만 렌더되어 함께 지워질 계정 데이터가 없다.
 */
internal class SignOutUseCase @Inject constructor(
    private val tokenManager: TokenManager,
) {
    suspend operator fun invoke() = tokenManager.signOut()
}
