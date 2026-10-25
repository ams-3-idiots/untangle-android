package com.untangle.feature.chat.domain.model

import com.untangle.core.network.error.HttpResponseStatus

internal sealed interface ChatOutcome<out T> {

    data class Success<T>(val value: T) : ChatOutcome<T>

    /**
     * [status] `null` = HTTP 응답 자체가 없었다(오프라인/전송 실패).
     * [quotaExceeded] = 429 중 본문 `title`이 `Quota exceeded`인 경우로, 잠시 후 재시도 안내가 틀리는 유일한 429다.
     * [oversizedTaskTitle] = 하위 단계가 서버 상한을 넘어 보내지 않은 할 일의 제목. [status]는 서버가 그 요청에
     * 돌려줄 422다.
     * [bundleNotPending] = 묶음 제출이 409 `question_set_not_pending`이나 서버 422(만료 포함)로 거절됐다 — 다시 보낼 수 없다.
     */
    data class Failure(
        val status: HttpResponseStatus?,
        val quotaExceeded: Boolean = false,
        val oversizedTaskTitle: String? = null,
        val bundleNotPending: Boolean = false,
    ) : ChatOutcome<Nothing>
}
