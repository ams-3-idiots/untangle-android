package com.untangle.feature.chat.presentation

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.ChatOutcome

/**
 * 이벤트 이름·파라미터 키·wire 값의 단일 출처. 세 제약이 이 파일의 형태를 정한다.
 * - **enum `.name`을 싣지 않는다** — 심볼 리네임이 리포트의 값을 조용히 바꾼다. 도메인 → wire 변환은
 *   아래 `when`이 유일한 지점이고, 새 분기는 컴파일 에러로 드러난다.
 * - **사용자가 쓴 문자열은 파라미터에 담지 않는다** — 제목·메모·대화 원문 대신 길이·개수만.
 * - **iOS와 공유하는 계약이다** — 같은 이름·같은 파라미터로 심어야 BigQuery에서 두 플랫폼이 합쳐진다.
 *
 * null 파라미터는 전송에서 빠져 "모름"을 뜻한다(0과 구분된다). `elapsed_ms`는 그 이벤트가 닫는
 * 단위의 지속 시간이다.
 */

/**
 * [ChatViewModel]이 사용자 문구를 고르는 분기와 **같은 분기** — 한쪽만 고치면 화면과 로그가 다른
 * 이야기를 한다. 원본 코드는 `http_code`가 따로 싣는다(5xx 안에서 503과 500은 다음 행동이 다르다).
 * 아래 [ChatOutcome.Failure] 오버로드도 같은 규율이다 — 두 분기의 순서와 갈림점이 같아야 한다.
 */
internal fun HttpResponseStatus?.wireName(): String = when {
    this == null -> "offline"
    code == 429 -> "rate_limited"
    code in 500..599 -> "server_error"
    code == 400 || code == 422 -> "invalid_request"
    code == 404 -> "session_expired"
    code == 401 || code == 403 -> "unauthorized"
    else -> "unknown"
}

internal fun ChatOutcome.Failure.wireName(): String =
    if (quotaExceeded) "quota_exceeded" else status.wireName()

/** [HttpResponseStatus.Unknown]의 -1은 코드가 아니라 "모델에 없음"이라 싣지 않는다. */
private fun HttpResponseStatus?.httpCodeOrNull(): Long? = this?.code?.takeIf { it > 0 }?.toLong()

internal fun AnalyticsHelper.logOnboardingChatEntered() = logEvent(EVENT_ONBOARDING_CHAT_ENTERED)

/** 진입 기록과 달리 **완주**한 사람만 센다. */
internal fun AnalyticsHelper.logOnboardingCompleted(savedCount: Int, elapsedMs: Long?) = logEvent(
    type = EVENT_ONBOARDING_COMPLETED,
    params = mapOf(
        PARAM_SAVED_COUNT to savedCount,
        PARAM_ELAPSED_MS to elapsedMs,
    ),
)

internal fun AnalyticsHelper.logChatAiFailed(
    onboarding: Boolean,
    status: HttpResponseStatus?,
) = logEvent(
    type = EVENT_CHAT_AI_FAILED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_STATUS to status.wireName(),
        PARAM_HTTP_CODE to status.httpCodeOrNull(),
    ),
)

private const val EVENT_ONBOARDING_CHAT_ENTERED = "onboarding_chat_entered"
private const val EVENT_ONBOARDING_COMPLETED = "onboarding_completed"
private const val EVENT_CHAT_AI_FAILED = "chat_ai_failed"

private const val PARAM_ONBOARDING = "onboarding"
private const val PARAM_SAVED_COUNT = "saved_count"
private const val PARAM_ELAPSED_MS = "elapsed_ms"
private const val PARAM_STATUS = "status"
private const val PARAM_HTTP_CODE = "http_code"
