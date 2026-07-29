package com.untangle.feature.chat.domain.model

/**
 * One saved todo — commit 결과(발급 UUID 부착·삽입 순서)이자 진입 판정의 오늘 미완료 할 일
 * ([HomeSnapshot.activeTasks]) — 카드 입장에선 둘 다 "지금 고를 수 있는 것들"이라 타입을 나누지 않는다.
 */
internal data class SavedTodo(
    val id: String,
    val title: String,
    val estimatedMinutes: Int?,
    /** 이미 딸린 하위 항목 수 — 방금 만들어진 행은 언제나 0이라 commit 결과에선 기본값이 곧 사실이다. */
    val subtaskCount: Int = 0,
)
