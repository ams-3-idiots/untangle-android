package com.untangle.feature.login.domain.repository

import kotlinx.coroutines.flow.Flow

internal interface OnboardingRepository {
    /** 완료 대기를 시작한 시각(UTC ISO-8601), 대기 중이 아니거나 이미 보냈으면 null. */
    fun observePendingSince(): Flow<String?>

    suspend fun markCompleted()
}
