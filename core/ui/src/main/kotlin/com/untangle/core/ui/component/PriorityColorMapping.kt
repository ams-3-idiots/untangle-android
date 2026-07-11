package com.untangle.core.ui.component

import com.untangle.core.common.model.Importance
import com.untangle.core.designsystem.theme.PriorityColors
import com.untangle.core.designsystem.theme.UntangleColors

/**
 * `Importance` → [PriorityColors] 매핑 (#110).
 *
 * 삭제된 designsystem 멤버 `UntangleColors.priority(PriorityLevel)`를 대체한다 —
 * `core:designsystem`은 도메인 타입(`Importance`)을 참조하지 않으므로(dependency matrix:
 * designsystem -> nothing) 색 트리플 슬롯([UntangleColors.priorityHigh] 등)만 노출하고,
 * 도메인 enum ↔ 색 트리플 매핑은 도메인 타입을 볼 수 있는 이 층(core:ui)이 소유한다.
 * `Importance`(core:common)를 소비하는 피처/컴포넌트가 같은 패키지
 * (`com.untangle.core.ui.component`)에서 import 없이 호출한다.
 */
fun UntangleColors.priority(importance: Importance): PriorityColors = when (importance) {
    Importance.HIGH -> priorityHigh
    Importance.MEDIUM -> priorityMedium
    Importance.LOW -> priorityLow
}
