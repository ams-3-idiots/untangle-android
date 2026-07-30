package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * 로그인이 남긴 이름 제안을 **1회 스냅샷**으로 읽는다(관찰 아님 — 화면이 떠 있는 동안 값이
 * 바뀌어 입력 중인 이름을 덮으면 안 된다). 제안 기록은 feature:login 소유.
 */
internal class GetSuggestedNameUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    suspend operator fun invoke(): String? = userPreferences.suggestedName.first()
}
