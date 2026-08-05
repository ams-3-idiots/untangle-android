package com.untangle.core.network

/**
 * 재귀 방지 sentinel — `feature:login`이 auth 엔드포인트(로그인/갱신) 요청에만 붙인다. 이 헤더가
 * 달린 401은 refresh를 건너뛴다(refresh 실패를 또 refresh하면 무한 재귀 + refresh가 쥔 mutex
 * 재진입 = 데드락). wire 직전 [interceptor.AuthSkipStripInterceptor]가 제거한다.
 */
const val AUTH_SKIP_HEADER = "X-Untangle-Auth-Skip"
