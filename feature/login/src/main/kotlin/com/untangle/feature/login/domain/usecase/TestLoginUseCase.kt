package com.untangle.feature.login.domain.usecase

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.login.domain.repository.LoginRepository
import javax.inject.Inject

internal class TestLoginUseCase @Inject constructor(
    private val repository: LoginRepository,
    private val userPreferences: UserPreferencesDataSource,
) {
    /** prod flavor에서는 항상 `false`. */
    val isAvailable: Boolean get() = repository.isTestLoginAvailable

    suspend operator fun invoke(): Result<Unit> {
        // 이 경로엔 provider 이름이 없다 — 해제하지 않으면 직전 계정 제안이 프리필된다.
        runCatchingCancellable { userPreferences.setSuggestedName(null) }
        return repository.testLogin()
    }
}
