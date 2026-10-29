package com.untangle.feature.notification.data.remote.service

import com.untangle.feature.notification.data.remote.dto.FirebaseTokenRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.PUT

internal interface FirebaseTokenService {

    @PUT("devices/push-token")
    suspend fun putFirebaseToken(@Body body: FirebaseTokenRequestDto): Response<Unit>
}
