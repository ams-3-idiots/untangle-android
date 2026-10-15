package com.untangle.feature.settings.data.remote.service

import retrofit2.Response
import retrofit2.http.DELETE

internal interface AccountService {

    /**
     * 서버가 지우는 계정 = `Authorization` 토큰이 식별하는 계정. 경로는 **앞슬래시 없는 상대
     * 경로** — baseUrl이 이미 `/api/v1/`로 끝나 앞슬래시를 붙이면 버전 프리픽스가 사라진다.
     */
    @DELETE("me")
    suspend fun deleteAccount(): Response<Unit>
}
