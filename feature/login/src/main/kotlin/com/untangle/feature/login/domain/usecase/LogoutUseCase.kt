package com.untangle.feature.login.domain.usecase

import com.untangle.feature.login.domain.repository.LoginRepository
import javax.inject.Inject

/**
 * UI 참조가 없을 수 있다 — 설정·강제 로그아웃은 세션 store를 직접 비우는 경로를 쓴다. 원격 revoke가
 * 필요한 경우를 위해 남겨 둔 역량이다.
 */
internal class LogoutUseCase @Inject constructor(
    private val repository: LoginRepository,
) {
    suspend operator fun invoke() = repository.logout()
}
