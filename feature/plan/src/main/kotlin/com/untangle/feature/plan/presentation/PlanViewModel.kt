package com.untangle.feature.plan.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.SettingsRoute
import com.untangle.feature.plan.R
import com.untangle.feature.plan.domain.repository.PlanRepository
import com.untangle.feature.plan.logPlanTaskStatusChanged
import com.untangle.feature.plan.presentation.util.weekOf
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
internal class PlanViewModel @Inject constructor(
    private val planRepository: PlanRepository,
    private val analyticsHelper: AnalyticsHelper,
) : BaseViewModel<PlanContract.State, PlanContract.Intent, PlanContract.Event, PlanContract.SideEffect>(
    PlanContract.State(today = planRepository.today()),
) {

    private val requestedDay = MutableStateFlow(currentState.selectedDay)

    init {
        viewModelScope.launch {
            requestedDay
                .flatMapLatest { day ->
                    planRepository.observeDay(day).map { tasks -> PlanContract.Event.DayLoaded(day, tasks) }
                }
                .collect { dispatch(it) }
        }
        viewModelScope.launch {
            uiState
                .map { weekOf(it.today) }
                .distinctUntilChanged()
                .flatMapLatest { week ->
                    planRepository.observeDaysWithTasks(week.first(), week.last())
                        .map { dates -> PlanContract.Event.DatesWithTasksLoaded(dates) }
                }
                .collect { dispatch(it) }
        }
    }

    override fun handleIntent(intent: PlanContract.Intent) {
        when (intent) {
            PlanContract.Intent.Resumed -> dispatch(PlanContract.Event.TodayRefreshed(planRepository.today()))
            is PlanContract.Intent.SelectDay -> selectDay(intent.day)
            is PlanContract.Intent.ToggleDone -> toggleDone(intent.taskId)
            is PlanContract.Intent.SaveScroll -> dispatch(PlanContract.Event.ScrollSaved(intent.day, intent.px))
            PlanContract.Intent.OpenSettings -> setSideEffect(PlanContract.SideEffect.Navigate(SettingsRoute))
        }
    }

    override fun reduce(state: PlanContract.State, event: PlanContract.Event): PlanContract.State =
        when (event) {
            is PlanContract.Event.DayLoaded -> state.copy(day = event.day, tasks = event.tasks)
            is PlanContract.Event.DaySelected -> state.copy(selectedDay = event.day, savedScroll = null)
            is PlanContract.Event.TodayRefreshed -> state.copy(today = event.today)
            is PlanContract.Event.DatesWithTasksLoaded -> state.copy(datesWithTasks = event.dates)
            // 날짜를 누른 뒤 옛 날짜의 타임라인이 내려가며 보내는 위치는 새 날짜의 것이 아니다.
            is PlanContract.Event.ScrollSaved ->
                if (event.day == state.selectedDay) {
                    state.copy(savedScroll = PlanContract.SavedScroll(event.day, event.px))
                } else {
                    state
                }
        }

    private fun selectDay(day: LocalDate) {
        if (day == currentState.selectedDay) return
        dispatch(PlanContract.Event.DaySelected(day))
        requestedDay.value = day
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
