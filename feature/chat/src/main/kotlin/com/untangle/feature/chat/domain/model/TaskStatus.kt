package com.untangle.feature.chat.domain.model

/**
 * Lifecycle status of a committed chat card [#84].
 *
 * Persistence is the **canonical lowercase string** `'active'` | `'done'` | `'archived'` on
 * `TaskEntity.status` (#95 — the old uppercase enum-`name` storage is retired), the same
 * convention feature:todo uses. The `data/repository/` ACL maps through an **explicit `when`**
 * (never `valueOf`/`.name`). A freshly committed card is always [ACTIVE] so it lands in the home
 * "할 일" section.
 */
internal enum class TaskStatus { ACTIVE, DONE, ARCHIVED }
