package com.untangle.core.database

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen

/**
 * 끝없이 수집하는 DAO Flow 전용 — DB 쿼리를 하는 마지막 연산 바로 뒤에 붙인다. `Flow.catch`는 금지: 대체값을 흘린 뒤
 * 완료돼 이후 쓰기를 영영 보지 못한다. `first()` 같은 일회성 읽기에 붙이면 실패 때 무한 대기한다.
 */
fun <T> Flow<T>.retryOnError(onError: (Throwable) -> Unit): Flow<T> =
    retryWhen { cause, attempt ->
        if (cause !is Exception || cause is CancellationException) return@retryWhen false
        onError(cause)
        // ponytail: attempt는 방출에 성공해도 되돌리지 않는다 — 되돌리면 방출 직후 재실패하는 소스가 백오프를 우회해 기록을 쏟는다. 대가는 오래 뒤의 실패도 상한 지연을 받는 것.
        delay(minOf(RETRY_MAX_DELAY_MS, RETRY_BASE_DELAY_MS shl attempt.coerceAtMost(MAX_SHIFT).toInt()))
        true
    }

private const val RETRY_BASE_DELAY_MS = 500L
private const val RETRY_MAX_DELAY_MS = 30_000L

// 500 shl 6 = 32s가 상한(30s)을 넘는 최소 지수다. 지수를 자르지 않으면 attempt 55부터 shl이 넘쳐 지연이 음수·0이 되고(60 제외) 64에서 500ms로 돌아온다.
private const val MAX_SHIFT = 6L
