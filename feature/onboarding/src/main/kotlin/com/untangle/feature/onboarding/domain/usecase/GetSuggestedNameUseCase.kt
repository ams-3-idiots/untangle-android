package com.untangle.feature.onboarding.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** **1회 스냅샷**이지 관찰이 아니다 — 화면이 떠 있는 동안 값이 바뀌어 입력을 덮으면 안 된다. */
internal class GetSuggestedNameUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    suspend operator fun invoke(): String? = userPreferences.suggestedName.first()
}
