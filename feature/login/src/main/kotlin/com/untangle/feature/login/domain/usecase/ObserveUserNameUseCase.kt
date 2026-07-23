package com.untangle.feature.login.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** 게이트가 결합하는 이름 신호 — `null`이면 온보딩 이름 화면. **저장**은 feature:onboarding 소유. */
internal class ObserveUserNameUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    operator fun invoke(): Flow<String?> = userPreferences.userName
}
