package com.untangle.feature.plan.presentation

import com.untangle.core.common.base.BaseViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
internal class PlanViewModel @Inject constructor() :
    BaseViewModel<PlanContract.State, PlanContract.Intent, PlanContract.Event, PlanContract.SideEffect>(
        PlanContract.State(day = LocalDate.now()),
    ) {

    override fun handleIntent(intent: PlanContract.Intent) = Unit

    override fun reduce(state: PlanContract.State, event: PlanContract.Event): PlanContract.State = state
}
