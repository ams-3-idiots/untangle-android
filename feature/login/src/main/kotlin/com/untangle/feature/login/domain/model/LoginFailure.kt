package com.untangle.feature.login.domain.model

import com.untangle.core.common.ui.UiText

/**
 * 문구가 [Throwable.message]가 아닌 별도 이름인 이유: 데이터 레이어엔 `Context`가 없어 문구는
 * 미해석 [UiText]여야 하는데, 그 이름으로는 `String?`인 상속 프로퍼티를 오버라이드할 수 없다.
 * 예외 자체의 message는 스택 트레이스용 비지역화 분류값([LoginFailureReason.wire])을 쓴다.
 */
internal class LoginFailure(
    val reason: LoginFailureReason,
    val userMessage: UiText,
) : Throwable(reason.wire)

/**
 * `login_failed`의 `reason` 분류 체계는 심볼 이름이 아니라 [wire] 문자열이다 — 이 값을 바꾸면
 * 지표 시계열이 갈린다.
 */
internal enum class LoginFailureReason(val wire: String) {
    CANCELLED("cancelled"),

    NO_ACCOUNT("no_account"),

    CREDENTIAL("credential"),

    INVALID_TOKEN("invalid_token"),

    VALIDATION("validation"),

    SERVER("server"),

    OFFLINE("offline"),

    DEV_UNAVAILABLE("dev_unavailable"),

    RATE_LIMITED("rate_limited"),

    UNKNOWN("unknown"),
}
