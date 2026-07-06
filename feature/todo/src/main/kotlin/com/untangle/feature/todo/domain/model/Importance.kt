package com.untangle.feature.todo.domain.model

/**
 * Task importance — 중요도 3단계 (screen-flow-v1 §0.3, TEA-295; replaces the old four-step
 * `Priority` P1~P4). Declaration order is significant: `HIGH` is the most important and `LOW`
 * the least, matching the home screen's high→low sort.
 *
 * The enum **name** is the canonical persistence string (`"HIGH"`/`"MEDIUM"`/`"LOW"`) that
 * `TodoEntity.importance` stores, so the `data/repository/` ACL round-trips with
 * `Importance.valueOf(entity.importance)` / `importance.name`. It also matches the design-system
 * [com.untangle.core.designsystem.theme.PriorityLevel] declaration order (High/Medium/Low), so
 * presentation bridges the two with `PriorityLevel.entries[importance.ordinal]`.
 *
 * Pure Kotlin — no Room/serialization annotations.
 */
internal enum class Importance { HIGH, MEDIUM, LOW }
