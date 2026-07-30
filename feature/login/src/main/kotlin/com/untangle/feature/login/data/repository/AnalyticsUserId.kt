package com.untangle.feature.login.data.repository

/**
 * 계측 식별자를 얻는 **유일한 지점**(GA4·Clarity 공용). 출처는 서버 계약 하나 —
 * `auth/login`이 준 userId이며, 세션과 함께 영속돼 로그인·rotation·콜드스타트·로그아웃 네 지점이
 * 모두 같은 값을 읽는다. 토큰 내부 구조(JWT claim)는 보지 않는다.
 *
 * `refresh`와 debug `test-login` 응답엔 userId가 없으므로 **저장된 값이 유일한 출처**다. 저장된
 * 값이 없으면 식별자 없이(익명) 둔다 — dev 로그인 세션과 저장 이전에 만들어진 세션이 그 경우다.
 *
 * 형태 검증에 실패하면 **null**이고 호출부는 `setUserId`를 건너뛴다: 틀린 식별자는 서로 다른
 * 사람의 이벤트를 한 사람으로 합쳐버려 없는 것보다 나쁘다.
 */
internal fun analyticsUserId(storedUserId: String?): String? =
    storedUserId?.takeIf(UUID_PATTERN::matches)

/**
 * 세션에 실을 식별자를 고른다. `auth/login`만 userId를 주므로 `refresh`·`test-login` 응답에서의
 * 부재는 **"모른다"이지 "없다"가 아니다** — [storedUserId]를 승계한다. 응답값을 그대로 덮으면 첫
 * rotation에서 식별자가 사라져 **세션 도중 익명**이 된다(폴백이 없어 복구되지 않는다).
 */
internal fun carriedUserId(responseUserId: String?, storedUserId: String?): String? =
    responseUserId ?: storedUserId

/**
 * 서버 userId는 36자 UUID다(실측). 이메일·공백·문장부호가 걸러져 PII가 GA4로 새지 않고, 예상 밖
 * 형식은 조용히 통과하는 대신 익명이 된다.
 */
private val UUID_PATTERN =
    Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
