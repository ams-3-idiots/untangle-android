package com.untangle.core.auth.api

/**
 * 저장된 세션이 비어 있을 때 콜드스타트 **1회** 조회되는 훅. 이 모듈이 하이드레이션 타이밍을 알기
 * 때문에 seam은 여기 있고, 무엇을 시도할지는 로그인 쪽이 정한다(release는 no-op) — core:network가
 * `TokenProvider`를 정의하고 바인딩은 밖에서 오는 것과 같은 배치다.
 *
 * 토큰을 저장하지 않고 **반환**한다 — [TokenManager]가 토큰 변이의 유일한 지점으로 남는다.
 * 게이트가 미인증으로 넘어가기 **전에** 불리므로 성공하면 로그인 화면이 깜빡이지 않는다.
 */
fun interface StartupAuthBootstrap {

    /** `null` = 시도하지 않았거나 실패. 실패는 삼키고 로그인 화면으로 degrade 한다. */
    suspend fun attempt(): AuthTokens?
}
