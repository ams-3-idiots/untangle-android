package com.untangle.feature.login.domain.usecase

import com.untangle.feature.login.domain.repository.LoginRepository
import javax.inject.Inject

/**
 * Best-effort remote revoke + always clears local → the gate returns to login. UI가 참조하지 않을
 * 수 있다 — 설정 로그아웃은 store clear 최소 경로, 강제 로그아웃은 SessionManager가 직접 clear
 * (원격 revoke가 필요한 경우를 위한 역량 유지 — 정본: feature/login/CLAUDE.md).
 */
internal class LogoutUseCase @Inject constructor(
    private val repository: LoginRepository,
) {
    suspend operator fun invoke() = repository.logout()
}
