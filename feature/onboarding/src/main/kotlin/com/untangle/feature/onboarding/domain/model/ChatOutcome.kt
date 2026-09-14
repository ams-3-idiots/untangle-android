package com.untangle.feature.onboarding.domain.model

import com.untangle.core.network.error.HttpResponseStatus

internal sealed interface ChatOutcome<out T> {

    data class Success<T>(val value: T) : ChatOutcome<T>

    /**
     * [status] `null` = HTTP 응답 자체가 없었다(오프라인/전송 실패).
     * [quotaExceeded] = 429 중 본문 `title`이 `Quota exceeded`인 경우로, 잠시 후 재시도 안내가 틀리는 유일한 429다.
     */
    data class Failure(
        val status: HttpResponseStatus?,
        val quotaExceeded: Boolean = false,
    ) : ChatOutcome<Nothing>
}
