package com.untangle.feature.todo.domain.model.todo

/**
 * Task importance — 중요도 3단계 (screen-flow-v1 §0.3, TEA-295; replaces the old four-step
 * `Priority` P1~P4). Declaration order is significant: `HIGH` is the most important and `LOW`
 * the least, matching the home screen's high→low sort.
 *
 * Persistence is the **integer code** `1`(HIGH) | `2`(MEDIUM) | `3`(LOW) on
 * `TaskEntity.importance` (#95 — the old enum-`name` string storage is retired). The
 * `data/repository/` ACL maps both directions through an **explicit `when`** (never
 * `.ordinal`/`.name`/`valueOf`), so reordering this enum is a compile-time no-op for storage.
 * A stored `NULL` (미지정) reads back as [LOW] — 미지정 기본 Low로 통일 (#99/#100, 수동 추가 기본과
 * 일치); no current write path stores NULL; revisit a nullable domain promotion when AI/서버 paths
 * start producing 미지정.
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
