package com.untangle.core.auth.remote

import com.untangle.core.network.checkResponse
import javax.inject.Inject

internal class AuthRemoteDataSource @Inject constructor(
    private val service: AuthService,
) {

    suspend fun guest(body: GuestRequestDto): TokenResponseDto = checkResponse(service.guest(body))

    suspend fun refresh(body: RefreshRequestDto): TokenResponseDto = checkResponse(service.refresh(body))

    /** 204 No Content. 비2xx는 던지고, 그 처리는 호출부의 best-effort 정책이 정한다. */
    suspend fun logout(body: RefreshRequestDto) {
        checkResponse(service.logout(body))
    }
}
