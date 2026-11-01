package com.untangle.feature.notification.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.notification.data.remote.dto.LocaleRequestDto
import com.untangle.feature.notification.data.remote.dto.TimeZoneRequestDto
import com.untangle.feature.notification.data.remote.service.NotificationAccountService
import javax.inject.Inject

internal class NotificationAccountRemoteDataSource @Inject constructor(
    private val notificationAccountService: NotificationAccountService,
) {

    suspend fun putTimeZone(accountId: String, timeZone: String) =
        checkResponse(notificationAccountService.putTimeZone(accountId, TimeZoneRequestDto(timeZone)))

    suspend fun putLocale(accountId: String, locale: String) =
        checkResponse(notificationAccountService.putLocale(accountId, LocaleRequestDto(locale)))
}
