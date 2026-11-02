package com.untangle.feature.notification.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.notification.data.remote.dto.InstallationRequestDto
import com.untangle.feature.notification.data.remote.dto.InstallationResponseDto
import com.untangle.feature.notification.data.remote.dto.NotificationProblemDto
import com.untangle.feature.notification.data.remote.service.NotificationInstallationService
import kotlinx.serialization.json.Json
import javax.inject.Inject

internal const val PROBLEM_STALE_OBSERVATION = "stale_installation_observation"
internal const val PROBLEM_INSTALLATION_NOT_FOUND = "installation_not_found"

private val PROBLEM_JSON = Json { ignoreUnknownKeys = true; isLenient = true }

internal class NotificationInstallationRemoteDataSource @Inject constructor(
    private val notificationInstallationService: NotificationInstallationService,
) {

    suspend fun putInstallation(
        installationId: String,
        accountId: String,
        body: InstallationRequestDto,
    ): InstallationResponseDto =
        checkResponse(notificationInstallationService.putInstallation(installationId, accountId, body))
}

internal fun HttpResponseException.errorCode(): String? {
    val body = cause?.message ?: return null
    return runCatching { PROBLEM_JSON.decodeFromString<NotificationProblemDto>(body).code }.getOrNull()
}
