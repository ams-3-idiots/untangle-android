package com.untangle.feature.login.domain.usecase

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.login.domain.model.ProviderCredential
import com.untangle.feature.login.domain.repository.LoginRepository
import javax.inject.Inject

/** Exchanges a Google idToken for a backend session, recording the name suggestion first. */
internal class LoginWithGoogleUseCase @Inject constructor(
    private val repository: LoginRepository,
    private val userPreferences: UserPreferencesDataSource,
) {
    suspend operator fun invoke(credential: ProviderCredential): Result<Unit> {
        // 순서가 계약 — 세션이 저장되는 순간 게이트가 온보딩으로 뒤집히고 이름 화면은 등장 즉시
        // 제안을 1회 읽는다. 교환 뒤에 쓰면 읽기가 쓰기를 앞질러 프리필이 조용히 빈다.
        // 이름이 없어도 쓴다(해제) — 안 그러면 직전 계정 제안이 남는다.
        runCatchingCancellable { userPreferences.setSuggestedName(credential.displayName) }
        return repository.loginWithGoogle(credential.idToken)
    }
}
