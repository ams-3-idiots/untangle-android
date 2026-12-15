package com.untangle.feature.timer.presentation

import androidx.lifecycle.viewModelScope
import com.untangle.core.common.base.BaseViewModel
import com.untangle.core.common.ui.UiText
import com.untangle.feature.timer.R
import com.untangle.feature.timer.domain.repository.FocusRecordRepository
import com.untangle.feature.timer.domain.repository.SessionRepository
import com.untangle.feature.timer.domain.repository.TaskRepository
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.segmentConfirmedAt
import com.untangle.feature.timer.domain.model.segmentRecord
import com.untangle.feature.timer.service.TimerCommands
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

/**
 * 세션을 자기 필드로 들지 않는다 — 화면과 함께 사라지는 이 클래스가 들면 화면이 닫힌 뒤의 알림이
 * 무엇을 근거로 갱신되는지 답할 수 없다. 소유자는 프로세스 범위의 `data/local`이고, 화면은
 * [SessionRepository]를 거쳐 읽고 쓴다. 세션의 수명(시작·정지·종료)만 [TimerCommands]로 서비스에
 * 맡긴다 — 그 셋은 알림에도 있어 두 표면이 같은 자리로 들어와야 한다.
 */
@HiltViewModel
internal class TimerViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val taskRepository: TaskRepository,
    private val focusRecordRepository: FocusRecordRepository,
    private val timerCommands: TimerCommands,
) : BaseViewModel<TimerContract.State, TimerContract.Intent, TimerContract.Event, TimerContract.SideEffect>(
    TimerContract.State(),
) {

    private var taskId: String? = null

    init {
        combine(sessionRepository.session, sessionRepository.nowElapsed) { session, nowElapsed ->
            TimerContract.Event.SessionChanged(session, nowElapsed)
        }.onEach { dispatch(it) }.launchIn(viewModelScope)
    }

    override fun handleIntent(intent: TimerContract.Intent) {
        when (intent) {
            is TimerContract.Intent.Enter -> onEnter(intent.taskId)

            is TimerContract.Intent.PickDuration ->
                dispatch(TimerContract.Event.DurationPicked(intent.minutes.coerceIn(DURATION_MINUTES)))

            is TimerContract.Intent.PickMode -> dispatch(TimerContract.Event.ModePicked(intent.mode))

            TimerContract.Intent.Start -> start(currentState.durationMinutes, currentState.mode)

            TimerContract.Intent.Pause -> timerCommands.pause()

            TimerContract.Intent.Resume -> timerCommands.resume()

            TimerContract.Intent.StartBreak -> start(BREAK_MINUTES, TimerMode.BREAK)

            is TimerContract.Intent.ToggleSubtask -> onToggleSubtask(intent.id)

            TimerContract.Intent.CompleteTask -> onCompleteTask()

            TimerContract.Intent.EndSession -> endSession()

            TimerContract.Intent.RequestExit ->
                if (currentState.isExitConfirmRequired) {
                    dispatch(TimerContract.Event.ExitDialogToggled(isVisible = true))
                } else {
                    endSession()
                }

            TimerContract.Intent.DismissExitDialog ->
                dispatch(TimerContract.Event.ExitDialogToggled(isVisible = false))

            TimerContract.Intent.ToggleKeepScreenOn -> {
                val isOn = !currentState.isKeepScreenOn
                dispatch(TimerContract.Event.KeepScreenOnToggled(isOn))
                setSideEffect(
                    TimerContract.SideEffect.ShowSnackbar(
                        UiText.Res(if (isOn) R.string.timer_keep_screen_on_enabled else R.string.timer_keep_screen_on_disabled),
                    ),
                )
            }

            TimerContract.Intent.BackToReady -> viewModelScope.launch {
                confirmSegment()
                timerCommands.finish()
            }
        }
    }

    override fun reduce(state: TimerContract.State, event: TimerContract.Event): TimerContract.State =
        when (event) {
            // TODO(#400): 지워진 할 일(`task == null`)의 화면 표현이 정해지면 바꾼다 — 그때까지
            //  마지막으로 읽은 값을 그대로 둔다.
            is TimerContract.Event.TaskLoaded -> state.copy(task = event.task ?: state.task)

            is TimerContract.Event.SessionChanged ->
                state.copy(session = event.session, nowElapsed = event.nowElapsed)

            is TimerContract.Event.DurationPicked -> state.copy(durationMinutes = event.minutes)

            is TimerContract.Event.ModePicked -> state.copy(mode = event.mode)

            is TimerContract.Event.ExitDialogToggled ->
                state.copy(isExitDialogVisible = event.isVisible)

            is TimerContract.Event.KeepScreenOnToggled -> state.copy(isKeepScreenOn = event.isOn)
        }

    private fun endSession() = viewModelScope.launch {
        confirmSegment()
        timerCommands.finish()
        setSideEffect(TimerContract.SideEffect.NavigateBack)
    }

    private fun onEnter(taskId: String) {
        if (this.taskId == taskId) return
        this.taskId = taskId
        viewModelScope.launch {
            taskRepository.observeTask(taskId).collect { dispatch(TimerContract.Event.TaskLoaded(it)) }
        }
    }

    private fun start(minutes: Int, mode: TimerMode) {
        val taskId = taskId ?: return
        // 스톱워치에는 정한 시간이 없다 — 서비스가 모드로 갈라 읽는다.
        val duration = if (mode == TimerMode.STOPWATCH) 0L else minutes * MILLIS_PER_MINUTE
        timerCommands.start(taskId, duration, mode)
    }

    private fun onToggleSubtask(id: String) {
        val subtask = currentState.orderedSubtasks.firstOrNull { it.id == id } ?: return
        val checked = !subtask.isDone
        viewModelScope.launch {
            // 확정된 구간은 되돌리지 않는다 — 체크를 풀었다고 그 시간에 그 작업을 하지 않은 것이 되지 않는다.
            if (checked) confirmSegment(id)
            // 목록은 Room `Flow`가 다시 방출한다 — 여기서 손으로 고치면 두 벌이 갈린다.
            taskRepository.setStatus(id, checked)
        }
    }

    /**
     * 지금까지의 구간을 [taskId]에 귀속시켜 저장하고 확정 지점을 옮긴다; null = 할 일 자신.
     * 세션을 내리는 세 길이 모두 이 자리를 지난다 — 휴식은 구간이 없고 포모 시간 종료 뒤의 구간은
     * 1분에 못 미쳐, 저장할 것이 없는 경우는 세지 않고도 걸러진다.
     * 단조 시각은 틱이 실어 보낸 값을 쓴다 — `SystemClock`은 이 클래스가 부를 자리가 아니고,
     * 확정 지점도 같은 값으로 옮기므로 틱 간격만큼의 오차는 다음 구간이 이어받는다.
     */
    private suspend fun confirmSegment(taskId: String? = null) = sessionRepository.withSessionLock {
        val session = sessionRepository.session.value ?: return@withSessionLock
        val observed = sessionRepository.nowElapsed.value
        val nowElapsed = if (session.plannedMillis == null) observed else minOf(observed, session.anchorElapsed)
        val at = Instant.now().minusMillis(observed - nowElapsed)
        session.segmentRecord(taskId, nowElapsed, at)?.let { focusRecordRepository.save(it) }
        sessionRepository.set(session.segmentConfirmedAt(nowElapsed, at), observed)
    }

    private fun onCompleteTask() {
        val taskId = taskId ?: return
        viewModelScope.launch {
            // 쓰기가 끝난 뒤 닫는다 — 먼저 닫으면 이 스코프가 취소돼 완료가 쓰이지 않는다.
            confirmSegment()
            taskRepository.setStatus(taskId, isDone = true)
            timerCommands.finish()
            setSideEffect(TimerContract.SideEffect.NavigateBack)
        }
    }
}
