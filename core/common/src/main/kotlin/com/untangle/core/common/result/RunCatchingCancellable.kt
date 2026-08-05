package com.untangle.core.common.result

import kotlin.coroutines.cancellation.CancellationException

/**
 * [runCatching]과 같되 **취소는 잡지 않는다** — [CancellationException]은 그대로 다시 던진다.
 *
 * 표준 [runCatching]은 `Throwable`을 잡으므로 코루틴 취소까지 [Result.failure]로 접는다. 그러면
 * 취소가 도메인 실패로 오분류되어 ① 취소된 스코프에서 실패 경로의 후속 코드가 계속 돌고
 * ② 사용자가 화면을 떠난 것이 크래시 리포트·실패 지표로 기록된다. suspend 호출을 감싸는
 * 자리에서는 이 함수를 쓴다.
 */
inline fun <R> runCatchingCancellable(block: () -> R): Result<R> =
    try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (throwable: Throwable) {
        Result.failure(throwable)
    }
