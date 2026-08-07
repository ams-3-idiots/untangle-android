package com.untangle.core.auth.impl.remote

import com.untangle.core.network.checkResponse
import javax.inject.Inject

internal class AuthRemoteDataSource @Inject constructor(
    private val service: AuthService,
) {

    suspend fun refresh(body: RefreshRequestDto): TokenResponseDto = checkResponse(service.refresh(body))
}
