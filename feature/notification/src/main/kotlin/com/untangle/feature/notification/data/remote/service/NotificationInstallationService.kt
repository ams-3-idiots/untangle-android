package com.untangle.feature.notification.data.remote.service

import com.untangle.feature.notification.data.remote.dto.InstallationRequestDto
import com.untangle.feature.notification.data.remote.dto.InstallationResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.Header
import retrofit2.http.PUT
import retrofit2.http.Path

internal interface NotificationInstallationService {

    @PUT("notification-installations/{id}")
    suspend fun putInstallation(
        @Path("id") installationId: String,
        @Header("X-Expected-Account") accountId: String,
        @Body body: InstallationRequestDto,
    ): Response<InstallationResponseDto>

    @DELETE("notification-installations/{id}")
    suspend fun deleteInstallation(
        @Path("id") installationId: String,
        @Header("X-Expected-Account") accountId: String,
    ): Response<Unit>
}
