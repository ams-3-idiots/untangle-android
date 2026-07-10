package com.untangle.feature.todo.domain.model.todo

/**
 * A single actionable item on the "할 일"(홈) screen (TEA-295).
 *
 * Pure domain value object — no Android/Room/serialization annotations. core:database owns the
 * persistence entity (`TaskEntity`, the mobile-agreed `tasks` schema — issue #95) and this
 * feature's `data/repository/` layer maps `TaskEntity` (+ the subtask-progress aggregate) ↔ [Todo].
 *
 * @param id stable identity — the UUID string this feature's `data/repository/` generated at
 *   insert (#95; there is no "not yet persisted" sentinel — a [Todo] always mirrors a stored row).
 * @param title user-facing task text.
 * @param importance which of the three importance buckets this belongs to (drives the badge +
 *   the active-section high→low sort).
 * @param status lifecycle bucket (활성/완료/보관) — decides which home section shows it.
 * @param estimatedMinutes optional "예상 소요 시간" shown as a card meta chip; null when unset.
 * @param memo optional free-form note (§0.3); surfaced as the card's muted secondary line.
 * @param sourceExcerpt optional non-destructive original input (AI path, REQ-AI-0b — the
 *   `source_excerpt` column, the old `raw` renamed in #95); not surfaced yet.
 * @param subtaskProgress present only when this parent has ≥1 subtask — drives the progress bar
 *   + "n/m" counter (spec §3 row 3); null otherwise.
 * @param nextStep title of the first still-active subtask — drives the "↳ 다음:" row
 *   (REQ-TD-6, spec §3 row 4); null when there is no remaining active subtask.
 * @param subtasks the actual child rows in sibling run order (`sort_order`, §4-B follow-up) — the
 *   home card's inline expand and the edit sheet's 하위 작업 list render these; empty when the
 *   parent has none. Done children are included (struck-through), matching what [subtaskProgress]
 *   aggregates.
 */
internal data class Todo(
    val id: String,
    val title: String,
    val importance: Importance,
    val status: TaskStatus,
    val estimatedMinutes: Int? = null,
    val memo: String? = null,
    val sourceExcerpt: String? = null,
    val subtaskProgress: SubtaskProgress? = null,
    val nextStep: String? = null,
    val subtasks: List<Subtask> = emptyList(),
)
