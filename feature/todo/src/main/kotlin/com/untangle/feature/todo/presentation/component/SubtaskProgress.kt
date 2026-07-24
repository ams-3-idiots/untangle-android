package com.untangle.feature.todo.presentation.component

import com.untangle.feature.todo.domain.model.todo.Subtask

/**
 * 부모의 하위작업 "n/m" 롤업 — 진행률은 view 관심사라 **presentation에서 파생**한다(도메인 [Subtask]
 * 리스트가 단일 소스). 홈 카드는 🔗 카운트로, 상세 시트는 [fraction] 바로 소비한다.
 */
internal data class SubtaskProgress(
    val done: Int,
    val total: Int,
) {
    /** Fill fraction in `0f..1f` for the progress bar. */
    val fraction: Float get() = if (total <= 0) 0f else done.toFloat() / total
}

/**
 * `null` = 하위작업 없음. 완료된 자식도 세므로, 카드가 미완료 행만 나열해도 "2/5"는 전체 자식
 * 기준으로 읽힌다.
 */
internal fun List<Subtask>.progress(): SubtaskProgress? =
    if (isEmpty()) null else SubtaskProgress(done = count { it.isDone }, total = size)
