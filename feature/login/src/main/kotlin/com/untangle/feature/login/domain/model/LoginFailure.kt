package com.untangle.feature.login.domain.model

/** 원인 예외는 담지 않는다 — 전송 예외가 presentation으로 새지 않게. */
internal class LoginFailure(
    val reason: LoginFailureReason,
    override val message: String,
) : Throwable(message)

/**
 * `login_failed`의 `reason` 택소노미는 심볼 이름이 아니라 [wire] 문자열이다 — 서버 응답 문구를
 * 그대로 실으면 응답이 바뀔 때마다 카디널리티가 늘어나므로 분류는 여기서 끝난다.
 */
internal enum class LoginFailureReason(val wire: String) {
    /** 사용자가 계정 선택 창을 닫음 — "시도했으나 이탈"이라 실패율과 섞으면 안 된다. */
    CANCELLED("cancelled"),

    NO_ACCOUNT("no_account"),

    CREDENTIAL("credential"),

    INVALID_TOKEN("invalid_token"),

    VALIDATION("validation"),

    SERVER("server"),

    OFFLINE("offline"),

    /** release에는 이 경로가 없다(debug 전용 dev seam). */
    DEV_UNAVAILABLE("dev_unavailable"),

    UNKNOWN("unknown"),
}
