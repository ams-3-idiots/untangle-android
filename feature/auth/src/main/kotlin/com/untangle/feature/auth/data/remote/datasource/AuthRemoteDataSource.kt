package com.untangle.feature.auth.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.auth.data.remote.dto.LoginRequestDto
import com.untangle.feature.auth.data.remote.dto.RefreshRequestDto
import com.untangle.feature.auth.data.remote.dto.TokenResponseDto
import com.untangle.feature.auth.data.remote.service.AuthApi
import javax.inject.Inject

/**
 * Thin RemoteDataSource seam — calls the feature's [AuthApi] and unwraps via
 * [checkResponse] (2xx body → DTO, non-2xx → HttpResponseException). It returns DTOs to the
 * Repository, which is the single exception→domain-error translation point (`runCatching`).
 * No error mapping happens here.
 */
internal class AuthRemoteDataSource @Inject constructor(
    private val api: AuthApi,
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
