package com.untangle.feature.plan.domain.model

/** [ids]는 지우기 직전에 남아 있어 실제로 지운 할 일이다. */
internal data class PlanDeletion(val ids: List<String>, val deletedAt: String)
