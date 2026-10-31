package com.untangle.feature.notification.data.remote.service

import com.untangle.feature.notification.data.remote.dto.PreferenceRequestDto
import com.untangle.feature.notification.data.remote.dto.PreferenceResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH

internal interface NotificationPreferenceService {

    @GET("notification-preferences")
    suspend fun getPreference(
        @Header("X-Expected-Account") accountId: String,
    ): Response<PreferenceResponseDto>

    @PATCH("notification-preferences")
    suspend fun patchPreference(
        @Header("X-Expected-Account") accountId: String,
        @Header("If-Match") revision: String,
        @Body body: PreferenceRequestDto,
    ): Response<PreferenceResponseDto>
}
