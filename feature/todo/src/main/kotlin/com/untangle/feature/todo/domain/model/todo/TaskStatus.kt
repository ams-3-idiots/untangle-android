package com.untangle.feature.todo.domain.model.todo

/**
 * Lifecycle status of a todo (screen-flow-v1 §0.3, TEA-295; replaces the old `done` Boolean):
 *  - [ACTIVE]: shown in the "할 일" section (the working list),
 *  - [DONE]: shown in the collapsed "완료" section (unchecking restores it, REQ-TD-3),
 *  - [ARCHIVED]: shown in the collapsed "나중에" section (tapping restores it, REQ-ED-3).
 *
 * Persistence is the **canonical lowercase string** `'active'` | `'done'` | `'archived'` on
 * `TaskEntity.status` (#95 — the old uppercase enum-`name` storage is retired). The
 * `data/repository/` ACL maps both directions through an **explicit `when`** (never
 * `valueOf`/`.name`), so the domain enum names stay Kotlin-conventional uppercase while the
 * stored strings follow the mobile-agreed DDL. Pure Kotlin — no persistence annotations.
 */
internal enum class TaskStatus { ACTIVE, DONE, ARCHIVED }
