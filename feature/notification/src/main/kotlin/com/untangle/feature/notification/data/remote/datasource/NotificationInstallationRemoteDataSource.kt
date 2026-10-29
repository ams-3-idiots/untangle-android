package com.untangle.feature.notification.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.notification.data.remote.dto.InstallationRequestDto
import com.untangle.feature.notification.data.remote.dto.InstallationResponseDto
import com.untangle.feature.notification.data.remote.dto.NotificationProblemDto
import com.untangle.feature.notification.data.remote.service.NotificationInstallationService
import kotlinx.serialization.json.Json
import javax.inject.Inject

internal const val PROBLEM_ACCOUNT_CHANGED = "account_changed"
internal const val PROBLEM_STALE_OBSERVATION = "stale_installation_observation"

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

/** 409 의 `problem+json` `code`. 본문이 없거나 그 형식이 아니면 null 이다. */
internal fun HttpResponseException.conflictCode(): String? {
    if (status != HttpResponseStatus.Conflict) return null
    val body = cause?.message ?: return null
    return runCatching { PROBLEM_JSON.decodeFromString<NotificationProblemDto>(body).code }.getOrNull()
}
