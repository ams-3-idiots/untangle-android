package com.untangle.feature.todo.domain.model.revisit

import java.time.LocalDate

/**
 * Revisit 화면의 "지난 활동일" 스냅샷(순수 도메인 값 — 조립은 `data/`). "지난 활동일"은 직전
 * 달력일이 아니라 **오늘 이전의 마지막 활동일**이다(3일 쉬었으면 3일 전 기록).
 *
 * @param day 이 기록의 논리적 날짜(새벽 4시 경계).
 * @param entries 그 날 배정됐던 할 일 전체 — **상한 미적용**(몇 개 보여줄지는 표시 정책 =
 *   presentation 소관). 순서는 DAO가 준 순서를 그대로 보존한다.
 */
internal data class RevisitRecord(
    val day: LocalDate,
    val entries: List<Entry>,
) {
    /**
     * 지난 날의 할 일 한 줄 — 회고라 제목·완료 여부만 든다(홈 [com.untangle.feature.todo.domain.model.todo.Todo]와
     * 별개 모델인 이유). [id]는 후속(그 항목만 되살리기 등)에서 행을 지목하기 위한 UUID.
     */
    internal data class Entry(val id: String, val title: String, val isDone: Boolean)

    val total: Int get() = entries.size

    val completed: Int get() = entries.count { it.isDone }

    /** 첫 미완료 항목의 제목(제안 문구 템플릿용) — 전부 완료면 null. */
    val firstUnfinishedTitle: String? get() = entries.firstOrNull { !it.isDone }?.title
}
