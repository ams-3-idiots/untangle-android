package com.untangle.feature.todo.domain.model.todo

/**
 * One child row of a parent [Todo] (§4-B follow-up, issue #61): the actual subtask rows behind
 * the card's "n/m" roll-up — rendered by the home card's inline expand and the edit sheet's
 * 하위 작업 section. Deliberately lean (no importance/estimate/nesting): a subtask is a
 * check-off step, and keeping it a separate value type avoids a recursive [Todo] shape.
 *
 * Pure domain value — built in `data/repository/` from child `TaskEntity` rows
 * (`parent_id IS NOT NULL`), in sibling run order (`sort_order` gap ordering, #95 — §5: array
 * order = run order).
 *
 * @param id stable identity (UUID string, #95) — used for the ACTIVE↔DONE check toggle.
 * @param title the step text.
 * @param isDone true when the row's status is DONE (renders struck-through; still listed so the
 *   expanded list matches the "n/m" aggregate).
 */
internal data class Subtask(
    val id: String,
    val title: String,
    val isDone: Boolean,
)
