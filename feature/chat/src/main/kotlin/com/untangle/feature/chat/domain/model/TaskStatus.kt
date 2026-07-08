package com.untangle.feature.chat.domain.model

/**
 * Lifecycle status of a committed chat card [#84].
 *
 * The enum `name` is the **canonical stored string** — it round-trips with `TodoEntity.status`
 * (`"ACTIVE"` | `"DONE"` | `"ARCHIVED"`), the same convention feature:todo uses. A freshly
 * committed card is always [ACTIVE] so it lands in the home "할 일" section.
 */
internal enum class TaskStatus { ACTIVE, DONE, ARCHIVED }
