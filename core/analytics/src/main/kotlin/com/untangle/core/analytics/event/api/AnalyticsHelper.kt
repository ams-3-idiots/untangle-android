package com.untangle.core.analytics.event.api

/**
 * GA4 wire 한도는 호출부가 아니라 구현이 집행한다(`AnalyticsParams`) — 잘못된 파라미터는 이벤트
 * 전체가 아니라 그 파라미터 하나를 잃는 쪽으로 degrade한다.
 */
interface AnalyticsHelper {
    /**
     * [params]는 String, Boolean, Int/Long/Short/Byte/Float/Double만 받는다(Boolean은 GA4에 boolean
     * 타입이 없어 문자열로, null은 생략, 그 외 타입은 drop). 도메인 객체가 아니라 **wire 값을
     * 명시**해 넘긴다 — `status.name`은 값처럼 읽히지만 심볼 리네임이 분류 체계를 조용히 바꾼다.
     */
    fun logEvent(type: String, params: Map<String, Any?> = emptyMap())

    fun setUserId(id: String?)

    fun setUserProperty(name: String, value: String?)
}
