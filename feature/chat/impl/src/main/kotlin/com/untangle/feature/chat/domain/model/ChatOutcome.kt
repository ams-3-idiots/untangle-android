package com.untangle.feature.chat.domain.model

import com.untangle.core.network.error.HttpResponseStatus

internal sealed interface ChatOutcome<out T> {

    data class Success<T>(val value: T) : ChatOutcome<T>

    /**
     * [status] `null` = HTTP 응답 자체가 없었다(오프라인/전송 실패).
     * [quotaExceeded] = 429 중 본문 `title`이 `Quota exceeded`인 경우로, 잠시 후 재시도 안내가 틀리는 유일한 429다.
     * [oversizedTaskTitle] = 하위 단계가 서버 상한을 넘어 보내지 않은 할 일의 제목. [status]는 서버가 그 요청에
     * 돌려줄 422다.
     * [tangleErrorCode] = 탱글이 만든 오류의 `error.code`(백엔드가 만든 오류면 null).
     * [sessionRejected] = 백엔드가 다른 사용자의 탱글 세션이라 거절한 403 — 새 `session_id`로 다시 시작해야 한다.
     */
    data class Failure(
        val status: HttpResponseStatus?,
        val quotaExceeded: Boolean = false,
        val oversizedTaskTitle: String? = null,
        val tangleErrorCode: String? = null,
        val sessionRejected: Boolean = false,
    ) : ChatOutcome<Nothing>
}
