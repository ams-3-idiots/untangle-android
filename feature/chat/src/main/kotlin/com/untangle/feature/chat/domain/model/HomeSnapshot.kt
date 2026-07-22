package com.untangle.feature.chat.domain.model

/**
 * 오늘(논리적 하루 — `core:common` `logicalTodayKey()`, 04:00 경계) 홈의 한 컷 (#148).
 *
 * 재방문 진입 정책의 **유일한 입력값**이다: 챗을 다시 열었을 때 어떤 대화로 시작할지를
 * "오늘 배정된 최상위 할 일이 몇 개인가"만으로 정한다
 * ([com.untangle.feature.chat.presentation.ChatEntry]). 그래서 여기 담기는 것도 딱 그 두 축이다 —
 * 쪼개기 후보로 그대로 쓸 수 있는 [activeTasks](미완료, DAO 정렬 순서 = 중요도→sort_order)와
 * 개수만 필요한 [doneCount].
 *
 * 하위작업·보관 항목은 세지 않는다(홈 스트림이 최상위·오늘 배정분만 방출한다) — "오늘 할 일 3개"의
 * 3은 홈 카드 개수라는 뜻이기 때문이다. Feature-local, `internal`.
 */
internal data class HomeSnapshot(
    val activeTasks: List<SavedTodo>,
    val doneCount: Int,
) {
    /** 오늘 배정된 최상위 할 일 수 (미완료 + 완료) — 진입 분기의 기준값. */
    val total: Int get() = activeTasks.size + doneCount
}
