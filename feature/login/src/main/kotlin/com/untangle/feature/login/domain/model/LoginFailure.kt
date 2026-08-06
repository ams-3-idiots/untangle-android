package com.untangle.feature.login.domain.model

import com.untangle.core.common.ui.UiText

/**
 * 로그인 실패의 도메인 표현. [userMessage]는 사용자에게 그대로 보이고 [reason]은 계측에 그대로 실린다 —
 * 한 곳에서 함께 정해지므로 스낵바 문구와 로그 분류가 어긋날 수 없다. 원인 예외는 담지 않는다
 * (전송 예외가 presentation으로 새지 않게).
 *
 * 문구가 [Throwable.message]가 아닌 별도 이름인 이유: 데이터 레이어엔 `Context`가 없어 문구는
 * 미해석 [UiText]여야 하는데, 그 이름으로는 `String?`인 상속 프로퍼티를 오버라이드할 수 없다.
 * 예외 자체의 message는 스택 트레이스용 비지역화 분류값([LoginFailureReason.wire])을 쓴다.
 */
internal class LoginFailure(
    val reason: LoginFailureReason,
    val userMessage: UiText,
) : Throwable(reason.wire)

/**
 * `login_failed`의 `reason` 값 집합. 택소노미는 심볼 이름이 아니라 [wire] 문자열이다 — 서버 응답
 * 문구를 그대로 실으면 응답이 바뀔 때마다 카디널리티가 늘어나므로 분류는 여기서 끝난다.
 */
internal enum class LoginFailureReason(val wire: String) {
    /** 계정 선택 창을 사용자가 닫음 — "시도했으나 이탈"이라 실패율과 섞으면 안 된다. */
    CANCELLED("cancelled"),

    /** 기기에 쓸 수 있는 Google 계정이 없음(사용자 상태). */
    NO_ACCOUNT("no_account"),

    /** 그 외 Credential Manager 실패(설정 오류·예상 못한 자격 증명 형식) — 서버엔 닿기 전. */
    CREDENTIAL("credential"),

    INVALID_TOKEN("invalid_token"),

    VALIDATION("validation"),

    /** 공통 처리 대상(404/5xx). 401은 앞 분기가 [INVALID_TOKEN]으로 가져간다. */
    SERVER("server"),

    OFFLINE("offline"),

    /** debug 전용 dev seam이 세션을 못 얻음 — release에는 이 경로가 없다. */
    DEV_UNAVAILABLE("dev_unavailable"),

    UNKNOWN("unknown"),
}
