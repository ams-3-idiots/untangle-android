package com.untangle.feature.plan.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.uiText
import com.untangle.feature.plan.R
import com.untangle.feature.plan.domain.repository.PlanRepository
import com.untangle.feature.plan.logPlanTaskStatusChanged
import com.untangle.feature.plan.presentation.contract.PlanContract
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class PlanViewModel @Inject constructor(
    private val planRepository: PlanRepository,
    private val analyticsHelper: AnalyticsHelper,
) : BaseViewModel<PlanContract.State, PlanContract.Intent, PlanContract.Event, PlanContract.SideEffect>(
    PlanContract.State(day = planRepository.today()),
) {

    private val requestedDay = MutableStateFlow(currentState.day)

    init {
        viewModelScope.launch {
            requestedDay
                .flatMapLatest { day ->
                    planRepository.observeDay(day).map { tasks -> PlanContract.Event.DayLoaded(day, tasks) }
                }
                .collect { dispatch(it) }
        }
    }

    override fun handleIntent(intent: PlanContract.Intent) {
        when (intent) {
            PlanContract.Intent.Resumed -> requestedDay.value = planRepository.today()
            is PlanContract.Intent.ToggleDone -> toggleDone(intent.taskId)
            is PlanContract.Intent.SaveScroll -> dispatch(PlanContract.Event.ScrollSaved(intent.px))
            is PlanContract.Intent.OpenTask,
            is PlanContract.Intent.DraftTitleChanged,
            is PlanContract.Intent.DraftMemoChanged,
            is PlanContract.Intent.DraftMinutesChanged,
            is PlanContract.Intent.DraftReminderChanged,
            PlanContract.Intent.DraftToggleDone,
            is PlanContract.Intent.DraftAddSubtask,
            is PlanContract.Intent.DraftUpdateSubtaskTitle,
            is PlanContract.Intent.DraftToggleSubtask,
            is PlanContract.Intent.DraftDeleteSubtask,
            PlanContract.Intent.SaveEdit,
            PlanContract.Intent.RequestCloseEdit,
            PlanContract.Intent.ConfirmDiscard,
            PlanContract.Intent.DismissDiscardPrompt,
            PlanContract.Intent.SplitTask,
            PlanContract.Intent.StartFocusTimer,
            PlanContract.Intent.DeleteFromEdit,
            -> Unit
        }
    }

    override fun reduce(state: PlanContract.State, event: PlanContract.Event): PlanContract.State =
        when (event) {
            is PlanContract.Event.DayLoaded -> state.copy(day = event.day, tasks = event.tasks)
            is PlanContract.Event.ScrollSaved -> state.copy(savedScrollPx = event.px)
            is PlanContract.Event.EditOpened,
            PlanContract.Event.EditClosed,
            is PlanContract.Event.DraftChanged,
            PlanContract.Event.DiscardPromptOpened,
            PlanContract.Event.DiscardPromptClosed,
            -> state
        }

    private fun toggleDone(taskId: String) {
        // 스냅샷은 쓰기 전에 뜬다. Room 재방출이 먼저 도착하면 완료된 행에서 읽어 from이 뒤집힌다.
        val task = currentState.tasks.firstOrNull { it.id == taskId } ?: return
        val toDone = !task.isDone
        viewModelScope.launch {
            runCatchingCancellable { planRepository.setDone(task.id, task.plannedFor, toDone) }
                .onSuccess { changed ->
                    if (changed) {
                        analyticsHelper.logPlanTaskStatusChanged(
                            taskId = task.id,
                            isSample = task.isSample,
                            toDone = toDone,
                            sizeAtCreation = task.estimatedMinutes,
                            subtaskCount = task.subtaskCount,
                            completedSubtasks = task.completedSubtaskCount,
                        )
                    }
                }
                .onFailure {
                    setSideEffect(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_check_failed)))
                }
        }
    }
}
