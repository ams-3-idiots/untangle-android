package com.untangle.feature.login.domain.usecase

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.login.domain.repository.LoginRepository
import javax.inject.Inject

internal class StartGuestSessionUseCase @Inject constructor(
    private val repository: LoginRepository,
    private val userPreferences: UserPreferencesDataSource,
) {
    suspend operator fun invoke(): Result<Unit> {
        // 이 경로에도 provider 표시 이름이 없다 — 해제하지 않으면 직전 계정 제안이 프리필된다.
        runCatchingCancellable { userPreferences.setSuggestedName(null) }
        return repository.startGuestSession()
    }
}
