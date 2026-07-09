package com.untangle.feature.todo.domain.model.todo

/**
 * A single actionable item on the "할 일"(홈) screen (TEA-295).
 *
 * Pure domain value object — no Android/Room/serialization annotations. core:database owns the
 * persistence entity (`TodoEntity`) and this feature's `data/repository/` layer maps
 * `TodoEntity` (+ the subtask-progress aggregate) ↔ [Todo].
 *
 * @param id stable identity; `0L` means "not yet persisted" (Room auto-generates on insert).
 * @param title user-facing task text.
 * @param importance which of the three importance buckets this belongs to (drives the badge +
 *   the active-section high→low sort).
 * @param status lifecycle bucket (활성/완료/보관) — decides which home section shows it.
 * @param estimatedMinutes optional "예상 소요 시간" shown as a card meta chip; null when unset.
 * @param memo optional free-form note (§0.3); not surfaced on the home card yet.
 * @param raw optional non-destructive original input (AI path, REQ-AI-0b); not surfaced yet.
 * @param subtaskProgress present only when this parent has ≥1 subtask — drives the progress bar
 *   + "n/m" counter (spec §3 row 3); null otherwise.
 * @param nextStep title of the first still-active subtask — drives the "↳ 다음:" row
 *   (REQ-TD-6, spec §3 row 4); null when there is no remaining active subtask.
 * @param subtasks the actual child rows, id-ordered (§4-B follow-up) — the home card's inline
 *   expand and the edit sheet's 하위 작업 list render these; empty when the parent has none.
 *   Done children are included (struck-through), matching what [subtaskProgress] aggregates.
 */
internal data class Todo(
    val id: Long = 0L,
    val title: String,
    val importance: Importance,
    val status: TaskStatus,
    val estimatedMinutes: Int? = null,
    val memo: String? = null,
    val raw: String? = null,
    val subtaskProgress: SubtaskProgress? = null,
    val nextStep: String? = null,
    val subtasks: List<Subtask> = emptyList(),
)
