package com.untangle.feature.login.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.login.data.remote.dto.LoginRequestDto
import com.untangle.feature.login.data.remote.dto.RefreshRequestDto
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.LoginApi
import javax.inject.Inject

internal class LoginRemoteDataSource @Inject constructor(
    private val api: LoginApi,
) {

    suspend fun login(body: LoginRequestDto): TokenResponseDto = checkResponse(api.login(body))

    suspend fun refresh(body: RefreshRequestDto): TokenResponseDto = checkResponse(api.refresh(body))

    // 204 No Content라 checkResponse를 쓰지 않는다(null body에 던진다).
    suspend fun logout(body: RefreshRequestDto) {
        api.logout(body)
    }
}
