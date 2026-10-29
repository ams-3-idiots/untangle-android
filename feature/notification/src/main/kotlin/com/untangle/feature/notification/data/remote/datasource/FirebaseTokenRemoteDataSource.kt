package com.untangle.feature.notification.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.notification.data.remote.dto.FirebaseTokenRequestDto
import com.untangle.feature.notification.data.remote.service.FirebaseTokenService
import javax.inject.Inject

private const val PLATFORM_ANDROID = "android"

internal class FirebaseTokenRemoteDataSource @Inject constructor(
    private val firebaseTokenService: FirebaseTokenService,
) {
    suspend fun putFirebaseToken(token: String, enabled: Boolean, timezone: String) =
        checkResponse(
            firebaseTokenService.putFirebaseToken(
                FirebaseTokenRequestDto(
                    token = token,
                    enabled = enabled,
                    platform = PLATFORM_ANDROID,
                    timezone = timezone,
                ),
            ),
        )
}
