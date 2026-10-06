package com.untangle.core.network.authenticator

import com.untangle.core.network.interceptor.AUTH_SKIP_HEADER
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

/**
 * 재시도 요청의 `Authorization`은 **여기서 직접** 세운다 —
 * [com.untangle.core.network.interceptor.AuthInterceptor]는 application 인터셉터라 Authenticator가
 * 만든 follow-up에는 다시 실행되지 않는다(맡기면 옛 토큰으로 나간다).
 *
 * 재귀·재시도 폭주 가드 2종: ① [AUTH_SKIP_HEADER]가 달린 401은 refresh 스킵(refresh 실패를 또
 * refresh하면 무한 재귀) ② 이미 1회 재시도한 응답이면 포기. null 반환 = 재시도 중단.
 */
internal class TokenAuthenticator(
    private val refresher: TokenRefresher,
) : Authenticator {
    override fun authenticate(route: Route?, response: Response): Request? {
        if (response.request.header(AUTH_SKIP_HEADER) != null) return null
        if (responseCount(response) >= 2) return null

        val stale = response.request.header("Authorization")
            ?.removePrefix("Bearer ")
            ?.trim()
        val fresh = refresher.refresh(stale) ?: return null

        return response.request.newBuilder()
            .header("Authorization", "Bearer $fresh")
            .build()
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
