package com.untangle.feature.plan.domain.model

internal enum class PlanListSection {
    ANYTIME,
    PLANNED,
    DONE,
    ;

    companion object {
        val DEFAULT_COLLAPSED: Set<PlanListSection> = setOf(DONE)
    }
}
