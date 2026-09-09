package com.untangle.feature.todo.domain.model.todo

import java.time.Instant

/**
 * @param importance UI에 노출되지 않는다 — 지정 경로가 없고 사용자 생성 행은 LOW 고정. 남은 효과는
 *   활성 목록 high→low 정렬뿐이며, 값은 모바일 공동 스키마 컬럼이라 AI/서버가 채운다.
 * @param sourceExcerpt 비파괴 원문(AI 경로) — 아직 화면 미노출.
 * @param subtasks 완료 포함 자식 행 — `data/`는 빈 리스트로 매핑하고 UseCase가 id로 붙인다.
 * @param remindAt 사용자가 정한 알림 시각, null = 알림 없음. 값만 담는다 — 알람 예약은 이 모듈
 *   밖(`:notification`)이 `tasks` 변경을 관찰해 스스로 맞춘다.
 */
internal data class Todo(
    val id: String,
    val title: String,
    val importance: Importance,
    val status: TaskStatus,
    val estimatedMinutes: Int? = null,
    val memo: String? = null,
    val sourceExcerpt: String? = null,
    val remindAt: Instant? = null,
    val subtasks: List<Subtask> = emptyList(),
)
