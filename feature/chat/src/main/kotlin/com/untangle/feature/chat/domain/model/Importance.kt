package com.untangle.feature.chat.domain.model

/**
 * Task importance level for a committed chat card [#84].
 *
 * Persistence is the **integer code** `1`(HIGH) | `2`(MEDIUM) | `3`(LOW) on
 * `TaskEntity.importance` (#95 — the old enum-`name` string storage is retired), the same
 * convention feature:todo uses. The `data/repository/` ACL maps through an **explicit `when`**
 * (never `.ordinal`/`.name`); a stored `NULL` (미지정) would read back as [MEDIUM], though chat
 * never reads importance today. Chat only ever seeds cards at [MEDIUM] (AI does not classify
 * importance yet), but the full ladder is modelled so the ACL maps to the exact stored value.
 */
internal enum class Importance { HIGH, MEDIUM, LOW }
