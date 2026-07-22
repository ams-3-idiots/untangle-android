package com.untangle.feature.todo.domain.model.todo

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus

/**
 * A single actionable item on the "할 일"(홈) screen (TEA-295).
 *
 * Pure domain value object — no Android/Room/serialization annotations. core:database owns the
 * persistence entity (`TaskEntity`, the mobile-agreed `tasks` schema — issue #95) and this
 * feature's `data/` layer maps `TaskEntity` ↔ [Todo] through `data/mapper/TaskMapper.kt` (#108).
 * [Importance]/[TaskStatus] are the **shared** core:common types (#110), not feature-local enums.
 *
 * Progress ("n/m") is not a domain field — it is **derived in presentation** from [subtasks]
 * (`List<Subtask>.progress()` in `presentation/component/SubtaskProgress.kt`, #108). The domain
 * only carries the raw child rows; the roll-up is a view concern. (The "다음 작업" title used to be
 * derived here too; that row was dropped from the card in #133.)
 *
 * @param id stable identity — the UUID string this feature's `data/` generated at insert (#95;
 *   there is no "not yet persisted" sentinel — a [Todo] always mirrors a stored row).
 * @param title user-facing task text.
 * @param importance which of the three importance buckets this belongs to. **UI에 더 이상 노출되지
 *   않는다 (#138 우선순위 UI 은퇴)** — 카드 체크서클 틴트(#99)도, 시트 picker도 사라졌고 사용자가
 *   지정할 경로 자체가 없다(사용자 생성 행은 저장 시 LOW 고정). 남은 효과는 **활성 목록의
 *   high→low 정렬**(DAO `CASE`)이며, 값 자체는 모바일 공동 스키마의 컬럼이라 AI/서버가 채운다.
 * @param status lifecycle bucket (활성/완료/보관) — decides which home section shows it.
 * @param estimatedMinutes optional "예상 소요 시간" shown as a card meta chip; null when unset.
 * @param memo optional free-form note (§0.3); surfaced as the card's muted secondary line.
 * @param sourceExcerpt optional non-destructive original input (AI path, REQ-AI-0b — the
 *   `source_excerpt` column, the old `raw` renamed in #95); not surfaced yet.
 * @param subtasks the actual child rows in sibling run order (`sort_order`, §4-B follow-up) — the
 *   home card's inline expand and the edit sheet's 하위 작업 list render these, and presentation
 *   derives the "n/m" count from them (#133 — the card's progress bar is gone). Empty when the parent has none; done
 *   children are included (struck-through). The `data/` layer maps parents with an empty list and
 *   [com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase] attaches the children by id.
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
