package com.untangle.feature.todo.domain.model.revisit

import java.time.LocalDate

/**
 * "지난 활동일"은 직전 달력일이 아니라 **오늘 이전의 마지막 활동일**이다(3일 쉬었으면 3일 전 기록).
 *
 * @param day 이 기록의 논리적 날짜(새벽 4시 경계).
 * @param entries 그 날 배정됐던 할 일 **전체** — 표시 상한은 presentation 소관이라 적용되지 않았다.
 */
internal data class RevisitRecord(
    val day: LocalDate,
    val entries: List<Entry>,
) {
    internal data class Entry(val id: String, val title: String, val isDone: Boolean)

    val total: Int get() = entries.size

    val completed: Int get() = entries.count { it.isDone }

    val firstUnfinishedTitle: String? get() = entries.firstOrNull { !it.isDone }?.title
}
