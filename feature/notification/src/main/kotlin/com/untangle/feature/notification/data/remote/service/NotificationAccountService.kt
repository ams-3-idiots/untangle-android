package com.untangle.feature.notification.data.remote.service

import com.untangle.feature.notification.data.remote.dto.LocaleRequestDto
import com.untangle.feature.notification.data.remote.dto.TimeZoneRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.PUT

internal interface NotificationAccountService {

    @PUT("me/time-zone")
    suspend fun putTimeZone(
        @Header("X-Expected-Account") accountId: String,
        @Body body: TimeZoneRequestDto,
    ): Response<Unit>

    @PUT("me/locale")
    suspend fun putLocale(
        @Header("X-Expected-Account") accountId: String,
        @Body body: LocaleRequestDto,
    ): Response<Unit>
}
