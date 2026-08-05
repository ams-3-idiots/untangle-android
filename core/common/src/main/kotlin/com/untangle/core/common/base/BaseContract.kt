package com.untangle.core.common.base

sealed interface BaseContract {
    interface State : BaseContract

    interface Intent : BaseContract

    interface ReducerEvent : BaseContract

    interface SideEffect : BaseContract
}
