package com.untangle.feature.login.domain.model

/**
 * [serverDetail]은 분류되지 않은 HTTP 실패에 서버가 실은 사유(RFC7807 `detail`)이고, 있으면 사용자
 * 문구로 그대로 쓴다. [Throwable.message]는 스택 트레이스용 비지역화 분류값([LoginFailureReason.wire])이다.
 */
internal class LoginFailure(
    val reason: LoginFailureReason,
    val serverDetail: String? = null,
) : Throwable(reason.wire)

/**
 * `login_failed`의 `reason` 분류 체계는 심볼 이름이 아니라 [wire] 문자열이다 — 이 값을 바꾸면
 * 지표 시계열이 갈린다.
 */
internal enum class LoginFailureReason(val wire: String) {
    VALIDATION("validation"),

    SERVER("server"),

    OFFLINE("offline"),

    RATE_LIMITED("rate_limited"),

    /** dev flavor 전용 — 개발 계정 seam이 세션을 돌려주지 못했다. */
    DEV_UNAVAILABLE("dev_unavailable"),

    UNKNOWN("unknown"),
}
