package com.untangle.feature.login.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.login.data.remote.dto.LoginRequestDto
import com.untangle.feature.login.data.remote.dto.RefreshRequestDto
import com.untangle.feature.login.data.remote.dto.TokenResponseDto
import com.untangle.feature.login.data.remote.service.LoginApi
import javax.inject.Inject

/**
 * Thin RemoteDataSource seam — calls the feature's [LoginApi] and unwraps via
 * [checkResponse] (2xx body → DTO, non-2xx → HttpResponseException). It returns DTOs to the
 * Repository, which is the single exception→domain-error translation point (`runCatching`).
 * No error mapping happens here.
 */
internal class LoginRemoteDataSource @Inject constructor(
    private val api: LoginApi,
) {

    suspend fun login(body: LoginRequestDto): TokenResponseDto = checkResponse(api.login(body))

    suspend fun refresh(body: RefreshRequestDto): TokenResponseDto = checkResponse(api.refresh(body))

    /**
     * Logout is `204 No Content` (empty body) so [checkResponse] must NOT be used — it would throw
     * on the null body. Best-effort: invoke and ignore the result; the repository never surfaces a
     * logout failure (local session is always cleared regardless).
     */
    suspend fun logout(body: RefreshRequestDto) {
        api.logout(body)
    }
}
