package com.untangle.core.network.authenticator

/**
 * Refresh seam. **non-suspend** — OkHttp `Authenticator`가 메인스레드 밖에서 동기 실행하므로
 * 블로킹(네트워크 왕복·mutex)이 허용된다.
 */
fun interface TokenRefresher {
    /**
     * @param staleAccessToken 401을 낳은 Bearer(없을 수 있다).
     * @return 재시도에 쓸 새 access token, 또는 포기(null = 세션이 이미 비워짐 → 강제 재로그인).
     */
    fun refresh(staleAccessToken: String?): String?
}
