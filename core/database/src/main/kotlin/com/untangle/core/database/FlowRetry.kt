package com.untangle.core.database

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.retryWhen

/**
 * 끝없이 수집하는 DAO Flow 전용 — DAO Flow 바로 뒤에 붙인다. `Flow.catch`는 금지: 대체값을 흘린 뒤
 * 완료돼 이후 쓰기를 영영 보지 못한다. `first()` 같은 일회성 읽기에 붙이면 실패 때 무한 대기한다.
 */
fun <T> Flow<T>.retryOnError(onError: (Throwable) -> Unit): Flow<T> =
    retryWhen { cause, attempt ->
        if (cause !is Exception || cause is CancellationException) return@retryWhen false
        onError(cause)
        // ponytail: attempt는 성공해도 리셋되지 않아 상한 지연에 머문다 — 방출 직후 재실패하는 소스가 기록을 쏟는 것을 막는 쪽을 택했다.
        delay(minOf(RETRY_MAX_DELAY_MS, RETRY_BASE_DELAY_MS shl attempt.coerceAtMost(MAX_SHIFT).toInt()))
        true
    }

private const val RETRY_BASE_DELAY_MS = 500L
private const val RETRY_MAX_DELAY_MS = 30_000L

// shl은 하위 6비트만 쓴다 — 지수를 6으로 잘라야 attempt가 커져도 지연이 상한에 머문다.
private const val MAX_SHIFT = 6L
