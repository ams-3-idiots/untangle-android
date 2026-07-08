package com.untangle.feature.chat.presentation.component

import com.untangle.core.designsystem.theme.PriorityLevel
import com.untangle.feature.chat.domain.model.Importance

/*
 * Domain [Importance] ↔ designsystem [PriorityLevel] bridge (feature:chat presentation).
 *
 * The shared core:ui detail sheet + picker chips are domain-free (`PriorityLevel`-based), so the
 * chat card detail sheet ([ChatCardDetailSheet]) maps its own domain enum ↔ `PriorityLevel` at the
 * call site (#84 연장). Both directions use an explicit `when` (not an ordinal index) so adding or
 * reordering either enum is a compile error here rather than a silent priority mis-map. Mirrors the
 * feature:todo `ImportanceBridge` (feature↛feature — each slice owns its own enum + bridge).
 */

/** Domain [Importance] → designsystem [PriorityLevel]. */
internal fun Importance.toPriorityLevel(): PriorityLevel = when (this) {
    Importance.HIGH -> PriorityLevel.High
    Importance.MEDIUM -> PriorityLevel.Medium
    Importance.LOW -> PriorityLevel.Low
}

/** Designsystem [PriorityLevel] → domain [Importance] (reverse — the picker selects a level). */
internal fun PriorityLevel.toImportance(): Importance = when (this) {
    PriorityLevel.High -> Importance.HIGH
    PriorityLevel.Medium -> Importance.MEDIUM
    PriorityLevel.Low -> Importance.LOW
}
