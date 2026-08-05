package com.untangle.feature.login.data.repository

/**
 * 형태 검증 실패는 **null**이고 호출부는 `setUserId`를 건너뛴다(fail-closed): 틀린 식별자는 서로
 * 다른 사람의 이벤트를 한 사람으로 합쳐 없는 것보다 나쁘다.
 */
internal fun analyticsUserId(storedUserId: String?): String? =
    storedUserId?.takeIf(UUID_PATTERN::matches)

/**
 * `auth/login`만 userId를 주므로 `refresh`·`test-login` 응답에서의 부재는 **"모른다"이지 "없다"가
 * 아니다**. 응답값으로 덮으면 첫 rotation에서 식별자가 사라져 세션 도중 익명이 된다(복구 불가).
 */
internal fun carriedUserId(responseUserId: String?, storedUserId: String?): String? =
    responseUserId ?: storedUserId

/** 서버 userId는 36자 UUID(실측). 이메일·공백이 걸러져 PII가 GA4로 새지 않는다. */
private val UUID_PATTERN =
    Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
