package com.untangle.core.database

import kotlin.time.Duration

/**
 * `tasks`의 미전송 행을 지금 서버에 올리는 seam. 구현은 `:sync`가 바인딩하고, 서버가 할 일을 읽는 요청을
 * 보내는 피처가 그 직전에 부른다.
 */
fun interface TaskFlusher {
    /** 어떤 경우에도 던지지 않는다. [budget]을 넘기면 기다림만 끝나고 올리기는 뒤에서 이어진다. */
    suspend fun flushPending(budget: Duration): TaskFlushResult
}

/** [wire]는 채팅 요청의 `X-Task-Flush` 헤더 값이다. */
enum class TaskFlushResult(val wire: String) {
    NONE("none"),
    FLUSHED("flushed"),

    /** 412 충돌·일시 오류로 보류된 행이 남았다. */
    PARTIAL("partial"),
    TIMEOUT("timeout"),
    OFFLINE("offline"),

    /** 인증 오류를 포함한 그 밖의 실패. */
    FAILED("failed"),
}
