package com.untangle.feature.todo.domain.model.todo

/**
 * Task importance — 중요도 3단계 (screen-flow-v1 §0.3, TEA-295; replaces the old four-step
 * `Priority` P1~P4). Declaration order is significant: `HIGH` is the most important and `LOW`
 * the least, matching the home screen's high→low sort.
 *
 * The enum **name** is the canonical persistence string (`"HIGH"`/`"MEDIUM"`/`"LOW"`) that
 * `TodoEntity.importance` stores, so the `data/repository/` ACL round-trips with
 * `Importance.valueOf(entity.importance)` / `importance.name`.
 *
 * Presentation bridges this domain enum to the design-system
 * [com.untangle.core.designsystem.theme.PriorityLevel] through an **explicit `when`** — not an
 * `.ordinal` index — in `presentation/component/ImportanceBridge.kt` (`toPriorityLevel()` /
 * `toImportance()`), so reordering either enum is a compile error there rather than a silent
 * colour/priority mis-map.
 *
 * Pure Kotlin — no Room/serialization annotations.
 */
internal enum class Importance { HIGH, MEDIUM, LOW }
