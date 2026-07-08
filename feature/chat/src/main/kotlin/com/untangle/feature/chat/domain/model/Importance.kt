package com.untangle.feature.chat.domain.model

/**
 * Task importance level for a committed chat card [#84].
 *
 * The enum `name` is the **canonical stored string** — it round-trips with
 * `TodoEntity.importance` (`"HIGH"` | `"MEDIUM"` | `"LOW"`), the same convention feature:todo
 * uses. Chat only ever commits at [MEDIUM] for now (AI does not classify importance yet), but the
 * full ladder is modelled so the ACL in `data/repository/` maps to the exact stored value.
 */
internal enum class Importance { HIGH, MEDIUM, LOW }
