package com.untangle.core.analytics.attribution.api

/**
 * MMP(광고 어트리뷰션) 전송 seam. 요금제가 표준 이벤트만 허용해 이벤트는 벤더 표준 카탈로그의
 * 닫힌 어휘라, 이벤트 이름 대신 메서드로 노출한다 — 호출부가 벤더 카테고리 문자열을 모른다.
 */
interface AttributionTracker {
    /** `Application.onCreate`의 메인 스레드에서만 — SDK 계약이다. */
    fun start()

    /** `AnalyticsHelper.setUserId`와 **같은 값** — null이면 식별자를 지운다. */
    fun setUserId(id: String?)

    /** [method]는 wire 값(예: `"guest"`)이다. 새 계정이 실제로 발급된 경우에만 부른다. */
    fun trackSignUp(method: String)

    fun trackTutorialCompleted()
}
