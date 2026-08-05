package com.untangle.feature.chat.domain.model

/**
 * 오늘 홈의 한 컷 — 재방문 진입 정책의 **유일한 입력값**. 하위작업·보관 항목은 세지 않는다 —
 * 진입 판정이 보는 수는 홈 카드 개수와 정의상 같아야 한다.
 */
internal data class HomeSnapshot(
    val activeTasks: List<SavedTodo>,
    val doneCount: Int,
) {
    /** 오늘 배정된 최상위 할 일 수 (미완료 + 완료) — 진입 분기의 기준값. */
    val total: Int get() = activeTasks.size + doneCount
}
