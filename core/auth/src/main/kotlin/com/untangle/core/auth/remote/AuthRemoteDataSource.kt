package com.untangle.core.auth.remote

import com.untangle.core.network.checkResponse
import javax.inject.Inject

internal class AuthRemoteDataSource @Inject constructor(
    private val service: AuthService,
) {

    suspend fun guest(body: GuestRequestDto): TokenResponseDto = checkResponse(service.guest(body))

    suspend fun refresh(body: RefreshRequestDto): TokenResponseDto = checkResponse(service.refresh(body))
}
