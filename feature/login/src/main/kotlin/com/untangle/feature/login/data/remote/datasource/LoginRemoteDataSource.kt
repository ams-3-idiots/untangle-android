package com.untangle.feature.login.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.login.data.remote.dto.LoginRequestDto
import com.untangle.feature.login.data.remote.dto.LoginResponseDto
import com.untangle.feature.login.data.remote.service.LoginService
import javax.inject.Inject

internal class LoginRemoteDataSource @Inject constructor(
    private val service: LoginService,
) {

    suspend fun login(body: LoginRequestDto): LoginResponseDto = checkResponse(service.login(body))
}
