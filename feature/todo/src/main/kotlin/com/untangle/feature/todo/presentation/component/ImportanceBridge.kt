package com.untangle.feature.todo.presentation.component

import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.feature.todo.domain.model.todo.Importance

/*
 * Domain [Importance] ↔ designsystem [PriorityLevel] bridge (feature:todo presentation).
 *
 * Preserved here after the picker chips were promoted to core:ui (`AttributePicker.kt` deleted,
 * #84 연장) — the shared chips are domain-free (`PriorityLevel`-based), so each feature maps its own
 * domain enum ↔ `PriorityLevel` at the call site. Consumed by `TodoCard` (check-circle tint, §4-C ①),
 * `TodoSheets` (`EditTodoSheet`/`AddTodoSheet` → the shared `UntangleDetailSheet`/`PriorityPickerChip`).
 *
 * Both directions use an explicit `when` (not an ordinal index) so adding/reordering either enum is a
 * compile error here rather than a silent colour/priority mis-map.
 */

/** Domain [Importance] → designsystem [PriorityLevel]. */
internal fun Importance.toPriorityLevel(): PriorityLevel = when (this) {
    Importance.HIGH -> PriorityLevel.High
    Importance.MEDIUM -> PriorityLevel.Medium
    Importance.LOW -> PriorityLevel.Low
}

/** Designsystem [PriorityLevel] → domain [Importance] (reverse — the picker chips select a level). */
internal fun PriorityLevel.toImportance(): Importance = when (this) {
    PriorityLevel.High -> Importance.HIGH
    PriorityLevel.Medium -> Importance.MEDIUM
    PriorityLevel.Low -> Importance.LOW
}
