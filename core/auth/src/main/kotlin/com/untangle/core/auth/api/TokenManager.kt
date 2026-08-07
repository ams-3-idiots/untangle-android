package com.untangle.core.auth.api

import kotlinx.coroutines.flow.StateFlow

/**
 * 토큰 수명주기의 **유일한 소유자**. 메모리 캐시·영속 사본·401 갱신·강제 로그아웃이 전부 이 뒤에
 * 있고, 바깥에서 토큰 문자열을 얻을 방법은 없다(요청에 붙이는 일은 core:network의 seam이 한다).
 *
 * 로그아웃은 이 인터페이스에 없다 — 세션을 비우는 주체는 설정 화면이고, 저장소를 비우면 이 모듈이
 * 관찰로 감지해 메모리 캐시와 [authState]를 따라 내린다(`core:datastore`
 * `UserPreferencesDataSource.clear()`).
 */
interface TokenManager {

    val authState: StateFlow<AuthState>

    /**
     * 토큰을 발급받은 쪽(로그인 교환·debug 지름길)이 부르는 유일한 커밋 지점. **메모리 먼저, 그다음
     * 저장 사본** — 로그인 직후 나가는 요청이 낡은 토큰을 읽으면 안 된다.
     *
     * @throws IllegalArgumentException 토큰이 비었을 때. 빈 토큰을 세션으로 커밋하면 게이트는
     *   인증됐다고 판단하는데 모든 요청이 401을 받는다.
     */
    suspend fun persist(tokens: AuthTokens)
}
