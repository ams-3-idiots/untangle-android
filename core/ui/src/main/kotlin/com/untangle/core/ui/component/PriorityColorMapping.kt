package com.untangle.core.ui.component

import com.untangle.core.common.model.Importance
import com.untangle.core.designsystem.theme.PriorityColors
import com.untangle.core.designsystem.theme.UntangleColors

/**
 * `Importance` → [PriorityColors] 매핑 — `core:designsystem`은 도메인 타입을 참조하지
 * 않으므로(매트릭스: designsystem → nothing) 색 트리플 슬롯만 노출하고, 도메인 enum ↔
 * 색 매핑은 도메인을 볼 수 있는 이 층(core:ui)이 소유한다(정본: core/ui/CLAUDE.md).
 */
fun UntangleColors.priority(importance: Importance): PriorityColors = when (importance) {
    Importance.HIGH -> priorityHigh
    Importance.MEDIUM -> priorityMedium
    Importance.LOW -> priorityLow
}
