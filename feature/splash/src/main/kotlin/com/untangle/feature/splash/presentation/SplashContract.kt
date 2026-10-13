package com.untangle.feature.splash.presentation

import com.untangle.core.common.base.BaseContract

internal interface SplashContract {
    data object State : BaseContract.State

    sealed interface Intent : BaseContract.Intent

    sealed interface Event : BaseContract.ReducerEvent

    sealed interface SideEffect : BaseContract.SideEffect {
        data object SessionAvailable : SideEffect

        data object SessionUnavailable : SideEffect
    }
}
