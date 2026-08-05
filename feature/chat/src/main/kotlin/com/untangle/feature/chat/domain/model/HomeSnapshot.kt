package com.untangle.feature.chat.domain.model

internal const val DAILY_TASK_CAP = 3

/** 하위작업·보관 항목은 세지 않는다 — 정원의 3은 오늘 홈 카드 개수라는 뜻. */
internal data class HomeSnapshot(
    val activeTasks: List<SavedTodo>,
    val doneCount: Int,
) {
    val total: Int get() = activeTasks.size + doneCount

    val isFull: Boolean get() = total >= DAILY_TASK_CAP
}
