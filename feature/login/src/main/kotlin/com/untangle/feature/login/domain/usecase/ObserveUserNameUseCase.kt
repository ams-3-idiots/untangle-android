package com.untangle.feature.login.domain.usecase

import com.untangle.core.datastore.user.UserPreferencesDataSource
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/**
 * 게이트가 결합하는 사용자 이름 스트림(#129) — `null`이면 미설정(→ 온보딩 이름 화면).
 * [ObserveLoginStateUseCase]와 짝을 이루는 게이트 신호용 얇은 래퍼.
 */
internal class ObserveUserNameUseCase @Inject constructor(
    private val userPreferences: UserPreferencesDataSource,
) {
    operator fun invoke(): Flow<String?> = userPreferences.userName
}
