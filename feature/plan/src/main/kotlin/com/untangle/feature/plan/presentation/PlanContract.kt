package com.untangle.feature.plan.presentation

import com.untangle.core.common.base.BaseContract

internal interface PlanContract {
    data object State : BaseContract.State

    sealed interface Intent : BaseContract.Intent

    sealed interface Event : BaseContract.ReducerEvent

    sealed interface SideEffect : BaseContract.SideEffect
}
