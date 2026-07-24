package com.untangle.feature.login.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.login.data.remote.dto.LoginRequestDto
import com.untangle.feature.login.data.remote.dto.RefreshRequestDto
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.LoginApi
import javax.inject.Inject

/** Thin RemoteDataSource seam — [checkResponse] unwrap only; exceptions propagate to the Repository. */
internal class LoginRemoteDataSource @Inject constructor(
    private val api: LoginApi,
) {

    suspend fun login(body: LoginRequestDto): TokenResponseDto = checkResponse(api.login(body))

    suspend fun refresh(body: RefreshRequestDto): TokenResponseDto = checkResponse(api.refresh(body))

    // 204 No Content: checkResponse는 null body에 던지므로 미사용. Best-effort — 로컬 세션은 결과와 무관하게 clear.
    suspend fun logout(body: RefreshRequestDto) {
        api.logout(body)
    }
}
