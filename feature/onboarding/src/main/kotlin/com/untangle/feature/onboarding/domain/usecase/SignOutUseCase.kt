package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import javax.inject.Inject

/**
 * 토큰만 비운다 — 이 화면은 `userName == null`일 때만 렌더되어 지울 계정 데이터가 없다.
 * 비우면 `:core:auth`가 관찰로 감지해 게이트가 로그인 화면으로 복귀한다.
 */
internal class SignOutUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    suspend operator fun invoke() = userPreferences.clearSession()
}
