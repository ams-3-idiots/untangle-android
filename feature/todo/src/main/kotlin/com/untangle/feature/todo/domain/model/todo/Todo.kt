package com.untangle.feature.todo.domain.model.todo

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus

/**
 * 홈 화면의 할 일 도메인 값(순수 — Android/Room 주석 없음). Entity 매핑은 `data/mapper/TaskMapper.kt`.
 * 진행률 "n/m"은 도메인 필드가 아니라 presentation이 [subtasks]에서 파생한다.
 *
 * @param importance UI에 노출되지 않는다(우선순위 UI 없음 — 사용자가 지정할 경로가 없고, 사용자 생성
 *   행은 저장 시 LOW 고정). 남은 효과는 활성 목록 high→low 정렬(DAO `CASE`)이며, 값은 모바일 공동
 *   스키마 컬럼이라 AI/서버가 채운다.
 * @param sourceExcerpt 비파괴 원문(AI 경로) — 아직 화면 미노출.
 * @param subtasks 형제 실행 순서(`sort_order`)의 자식 행(완료 포함) — `data/`는 부모를 빈 리스트로
 *   매핑하고 [com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase]가 id로 자식을 붙인다.
 */
internal data class Todo(
    val id: String,
    val title: String,
    val importance: Importance,
    val status: TaskStatus,
    val estimatedMinutes: Int? = null,
    val memo: String? = null,
    val sourceExcerpt: String? = null,
    val subtasks: List<Subtask> = emptyList(),
)
