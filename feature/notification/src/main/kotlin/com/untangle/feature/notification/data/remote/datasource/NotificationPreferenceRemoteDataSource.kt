package com.untangle.feature.notification.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.notification.data.remote.dto.PreferenceRequestDto
import com.untangle.feature.notification.data.remote.dto.PreferenceResponseDto
import com.untangle.feature.notification.data.remote.service.NotificationPreferenceService
import javax.inject.Inject

internal class NotificationPreferenceRemoteDataSource @Inject constructor(
    private val notificationPreferenceService: NotificationPreferenceService,
) {

    suspend fun getPreference(accountId: String): PreferenceResponseDto =
        checkResponse(notificationPreferenceService.getPreference(accountId))

    suspend fun patchPreference(accountId: String, revision: Long, reengagementEnabled: Boolean): PreferenceResponseDto =
        checkResponse(
            notificationPreferenceService.patchPreference(
                accountId = accountId,
                revision = "\"$revision\"",
                body = PreferenceRequestDto(reengagementEnabled),
            ),
        )
}
