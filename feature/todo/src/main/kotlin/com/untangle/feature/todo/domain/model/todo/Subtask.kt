package com.untangle.feature.todo.domain.model.todo

/**
 * One child row of a parent [Todo] (§4-B follow-up, issue #61): the actual subtask rows behind
 * the card's "n/m" roll-up — rendered by the home card's inline expand and the edit sheet's
 * 하위 작업 section. Still deliberately lean (no importance, no nesting): a subtask is a check-off
 * step, and keeping it a separate value type avoids a recursive [Todo] shape.
 *
 * **#157 — the "no estimate" half of that leanness is retired, estimate only.** When #61 introduced
 * this type, chat had no data layer at all (담기 실저장 #84 and the live AI backend #120 came later),
 * so nothing could ever fill a child's `estimated_minutes`. Today AI 쪼개기 writes exactly that
 * column on every step it produces (`tasks.estimated_minutes`, #95), and the read ACL was the only
 * place it was still dropped — the parent [Todo] mapped and rendered its estimate while its children
 * silently lost theirs. A value the product persists must not disappear on the way to the screen, so
 * [estimatedMinutes] rides along. The other axes stay off the type: importance is retired from the
 * product surface (#138) and nesting is not a shape this feature supports.
 *
 * Pure domain value — built in `data/mapper/TaskMapper.kt` from child `TaskEntity` rows
 * (`parent_id IS NOT NULL`), in sibling run order (`sort_order` gap ordering, #95 — §5: array
 * order = run order).
 *
 * @param id stable identity (UUID string, #95) — used for the ACTIVE↔DONE check toggle.
 * @param title the step text.
 * @param isDone true when the row's status is DONE (renders struck-through; still listed so the
 *   expanded list matches the derived "n/m" progress).
 * @param parentId id of the owning parent [Todo] — carried so
 *   [com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase] can `groupBy` the flat
 *   subtask stream and attach each child to its parent (the repository stays thin, #108).
 * @param estimatedMinutes 이 단계에 걸릴 것으로 본 시간(분), 없으면 null (#157). AI 쪼개기가 채워
 *   저장한 값을 **표시만** 한다 — 하위 행에는 편집 경로가 없고(디자인 정본 부재, D3), 사용자가 직접
 *   추가한 하위작업은 `AddSubtaskUseCase`가 지금도 null로 넣는다.
 */
internal data class Subtask(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val parentId: String,
    val estimatedMinutes: Int? = null,
)
