package com.untangle.core.common.result

import kotlin.coroutines.cancellation.CancellationException

/**
 * suspend 호출을 감쌀 때는 [runCatching] 대신 이것을 쓴다. 표준 [runCatching]은 취소까지
 * [Result.failure]로 접어, 취소된 스코프에서 실패 경로가 계속 돌고 화면을 떠난 것이 크래시
 * 리포트·실패 지표로 기록된다.
 */
inline fun <R> runCatchingCancellable(block: () -> R): Result<R> =
    try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (throwable: Throwable) {
        Result.failure(throwable)
    }
