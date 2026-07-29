package com.untangle.feature.chat.domain.model

/**
 * "오늘 할 일"의 정원 — 진입 판정·BD 픽 상한·write-first 저장 가드가 읽는 **단일 출처**라
 * presentation이 아니라 도메인에 산다(세 곳이 각자 상수를 들면 한 곳만 고쳐져 정원이 새어 나간다).
 */
internal const val DAILY_TASK_CAP = 3

/**
 * 오늘 홈의 한 컷 — 재방문 진입 정책의 **유일한 입력값**. 하위작업·보관 항목은 세지 않는다 —
 * "오늘 할 일 3개"의 3은 홈 카드 개수라는 뜻이다.
 */
internal data class HomeSnapshot(
    val activeTasks: List<SavedTodo>,
    val doneCount: Int,
) {
    /** 오늘 배정된 최상위 할 일 수 (미완료 + 완료) — 진입 분기의 기준값. */
    val total: Int get() = activeTasks.size + doneCount

    /** 오늘 정원이 찼다 — 새 최상위 할 일을 만드는 모든 경로가 이 술어 하나를 본다. */
    val isFull: Boolean get() = total >= DAILY_TASK_CAP
}
