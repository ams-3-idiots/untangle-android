package com.untangle.feature.chat.domain.model

import com.untangle.core.network.error.HttpResponseStatus

internal sealed interface ChatOutcome<out T> {

    data class Success<T>(val value: T) : ChatOutcome<T>

    /** [status] `null` = HTTP 응답 자체가 없었다(오프라인/전송 실패). */
    data class Failure(val status: HttpResponseStatus?) : ChatOutcome<Nothing>
}
