package com.untangle.feature.chat.domain.model

import com.untangle.core.network.error.HttpResponseStatus

/**
 * AI 호출 결과 — error handling is intentionally coarse(**no per-feature error enum**): 전송 예외
 * 대신 [HttpResponseStatus]만 `data/`를 넘고, ViewModel이 스낵바 하나로 바꾼다.
 */
internal sealed interface ChatOutcome<out T> {

    data class Success<T>(val value: T) : ChatOutcome<T>

    /** [status] = the server's HTTP status, or `null` when no HTTP response was received (offline/transport). */
    data class Failure(val status: HttpResponseStatus?) : ChatOutcome<Nothing>
}
