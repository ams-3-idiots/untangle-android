package com.untangle.feature.plan.domain.model

internal enum class PlanListSection {
    ANYTIME,
    PLANNED,
    DONE,
    ;

    companion object {
        /** 저장된 접힘 값이 없는 섹션은 이 집합에 들었는지로 읽는다. */
        val DEFAULT_COLLAPSED: Set<PlanListSection> = setOf(DONE)
    }
}
