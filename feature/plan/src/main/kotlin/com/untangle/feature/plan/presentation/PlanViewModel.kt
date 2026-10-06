package com.untangle.feature.plan.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.ui.uiText
import com.untangle.core.navigation.SettingsRoute
import com.untangle.feature.plan.R
import com.untangle.feature.plan.domain.repository.PlanRepository
import com.untangle.feature.plan.logPlanTaskCreated
import com.untangle.feature.plan.logPlanTaskStatusChanged
import com.untangle.feature.plan.presentation.contract.state.PlanAddUiState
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
    private val crashReporter: CrashReporter,
) : BaseViewModel<PlanContract.State, PlanContract.Intent, PlanContract.Event, PlanContract.SideEffect>(
    PlanContract.State(today = planRepository.today()),
) {

    private val requestedDay = MutableStateFlow(currentState.selectedDay)
    private var addInFlight = false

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
        viewModelScope.launch {
            planRepository.observeAnytimeCollapsed().collect {
                dispatch(PlanContract.Event.AnytimeCollapsedLoaded(it))
            }
        }
    }

    override fun handleIntent(intent: PlanContract.Intent) {
        when (intent) {
            PlanContract.Intent.Resumed -> dispatch(PlanContract.Event.TodayRefreshed(planRepository.today()))
            is PlanContract.Intent.SelectDay -> selectDay(intent.day)
            is PlanContract.Intent.ToggleDone -> toggleDone(intent.taskId)
            is PlanContract.Intent.SaveScroll -> dispatch(PlanContract.Event.ScrollSaved(intent.day, intent.px))
            PlanContract.Intent.OpenSettings -> setSideEffect(PlanContract.SideEffect.Navigate(SettingsRoute))
            PlanContract.Intent.OpenAdd -> openAdd()
            PlanContract.Intent.CloseAdd -> dispatch(PlanContract.Event.AddClosed)
            is PlanContract.Intent.ChangeAddMinutes -> dispatch(PlanContract.Event.AddMinutesChanged(intent.minutes))
            is PlanContract.Intent.SubmitAdd -> submitAdd(intent.title, intent.memo)
            is PlanContract.Intent.ConfirmAddSchedule ->
                dispatch(PlanContract.Event.AddScheduleChanged(intent.day, intent.startTime))
            PlanContract.Intent.ToggleAnytime -> toggleAnytime()
        }
    }

    override fun reduce(state: PlanContract.State, event: PlanContract.Event): PlanContract.State =
        when (event) {
            is PlanContract.Event.DayLoaded -> state.copy(day = event.day, tasks = event.tasks)
            is PlanContract.Event.DaySelected -> state.copy(selectedDay = event.day, savedScroll = null)
            is PlanContract.Event.TodayRefreshed -> state.copy(today = event.today)
            is PlanContract.Event.DatesWithTasksLoaded -> state.copy(datesWithTasks = event.dates)
            is PlanContract.Event.ScrollSaved -> state.copy(savedScroll = PlanContract.SavedScroll(event.day, event.px))
            is PlanContract.Event.AddOpened -> state.copy(add = event.add)
            PlanContract.Event.AddClosed -> state.copy(add = null)
            is PlanContract.Event.AddMinutesChanged -> state.copy(add = state.add?.copy(estimatedMinutes = event.minutes))
            is PlanContract.Event.AddScheduleChanged ->
                state.copy(add = state.add?.copy(day = event.day, startTime = event.startTime))
            is PlanContract.Event.AnytimeCollapsedLoaded -> state.copy(anytimeCollapsed = event.collapsed)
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

    // 반영은 스토어 관찰이 한다. 쓰기가 실패하면 접힘 상태는 그대로 남는다.
    private fun toggleAnytime() {
        val collapsed = !currentState.anytimeCollapsed
        viewModelScope.launch {
            runCatchingCancellable { planRepository.setAnytimeCollapsed(collapsed) }
                .onFailure { crashReporter.recordException(it) }
        }
    }

    private fun openAdd() {
        if (currentState.add != null) return
        dispatch(PlanContract.Event.AddOpened(PlanAddUiState(day = currentState.selectedDay, today = planRepository.today())))
    }

    private fun submitAdd(title: String, memo: String?) {
        val add = currentState.add ?: return
        if (title.isBlank() || addInFlight) return
        addInFlight = true
        viewModelScope.launch {
            try {
                runCatchingCancellable {
                    planRepository.addTask(title, memo, add.day, add.startTime, add.estimatedMinutes, remindAt = null)
                }
                    .onSuccess { added ->
                        analyticsHelper.logPlanTaskCreated(
                            taskId = added.id,
                            sizeAtCreation = add.estimatedMinutes,
                            titleLength = title.trim().length,
                            memoLength = memo.orEmpty().trim().length,
                            isToday = planRepository.today() == add.day,
                            hasStartTime = add.startTime != null,
                        )
                        dispatch(PlanContract.Event.AddClosed)
                        if (added.isReminderRejected) {
                            setSideEffect(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_reminder_past)))
                        }
                    }
                    .onFailure {
                        crashReporter.recordException(it)
                        dispatch(PlanContract.Event.AddClosed)
                        setSideEffect(PlanContract.SideEffect.ShowMessage(uiText(R.string.plan_snackbar_add_failed)))
                    }
            } finally {
                addInFlight = false
            }
        }
    }
}
