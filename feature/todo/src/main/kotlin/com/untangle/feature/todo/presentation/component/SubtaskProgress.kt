package com.untangle.feature.todo.presentation.component

import com.untangle.feature.todo.domain.model.todo.Subtask

internal data class SubtaskProgress(
    val done: Int,
    val total: Int,
) {
    val fraction: Float get() = if (total <= 0) 0f else done.toFloat() / total
}

/**
 * `null` = 하위작업 없음. 완료된 자식도 세므로, 카드가 미완료 행만 나열해도 "2/5"는 전체 자식
 * 기준으로 읽힌다.
 */
internal fun List<Subtask>.progress(): SubtaskProgress? =
    if (isEmpty()) null else SubtaskProgress(done = count { it.isDone }, total = size)

/**
 * 총량은 [parentEstimate]가 우선이고, 없을 때만 자식 합으로 근사한다. 자식 합이 총량을 넘을 수
 * 있어(자식이 나중에 붙거나 총량이 낮게 잡힘) 0으로 clamp한다.
 *
 * `null` = 총량을 세울 근거가 없어 시간 라벨을 그리지 않는다.
 */
internal fun List<Subtask>.remainingMinutes(parentEstimate: Int?): Int? {
    val subtotal = sumOf { it.estimatedMinutes ?: 0 }
    val base = parentEstimate ?: subtotal.takeIf { it > 0 } ?: return null
    val doneMinutes = filter { it.isDone }.sumOf { it.estimatedMinutes ?: 0 }
    return (base - doneMinutes).coerceAtLeast(0)
}
