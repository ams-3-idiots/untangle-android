package com.untangle.feature.timer.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerPhase
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.domain.model.Subtask
import com.untangle.feature.timer.domain.model.Task
import com.untangle.feature.timer.domain.model.displaySeconds
import com.untangle.feature.timer.domain.model.elapsedMillis
import com.untangle.feature.timer.domain.model.phase
import com.untangle.feature.timer.domain.model.remainingMillis
import java.time.Instant

internal const val MILLIS_PER_MINUTE = 60_000L

internal const val MILLIS_PER_HOUR = 3_600_000L

internal const val SECONDS_PER_MINUTE = 60L

internal val DURATION_MINUTES = 5..180

internal const val BREAK_MINUTES = 5

internal interface TimerContract {

    data class State(
        /** null = 할 일을 아직 읽지 못한 구간. 로딩 여부와 내용이 한 값이라 둘이 어긋나지 않는다. */
        val task: Task? = null,
        val durationMinutes: Int = 25,
        /** 준비 상태에서 고른 모드 — 시작하면 이 값이 세션에 실린다. */
        val mode: TimerMode = TimerMode.POMODORO,
        val session: TimerSession? = null,
        val nowElapsed: Long = 0L,
        val isExitDialogVisible: Boolean = false,
        val isKeepScreenOn: Boolean = false,
    ) : BaseContract.State {

        val isLoading: Boolean get() = task == null

        val title: String get() = task?.title.orEmpty()

        val phase: TimerPhase get() = session.phase(nowElapsed)

        val displaySeconds: Long
            get() = session?.displaySeconds(nowElapsed)
                ?: if (mode == TimerMode.STOPWATCH) 0L else durationMinutes * SECONDS_PER_MINUTE

        /** 링이 채우는 것은 경과 비율이다. 스톱워치는 끝이 없어 한 시간마다 한 바퀴를 채운다. */
        val elapsedFraction: Float
            get() {
                val session = session ?: return 0f
                val fraction = if (session.mode == TimerMode.STOPWATCH) {
                    session.elapsedMillis(nowElapsed) % MILLIS_PER_HOUR / MILLIS_PER_HOUR.toFloat()
                } else {
                    val planned = session.plannedMillis?.takeIf { it > 0L } ?: return 0f
                    (planned - session.remainingMillis(nowElapsed)).toFloat() / planned
                }
                return fraction.coerceIn(0f, 1f)
            }

        /** 휴식·시간 종료에는 없다 — 시간 종료 화면은 본문에 `할 일 완료`가 있다. */
        val isCompleteChipVisible: Boolean
            get() = phase == TimerPhase.READY || phase == TimerPhase.RUNNING || phase == TimerPhase.PAUSED

        /** 시간이 흐르는 상태에만 둔다 — 감춰진 상태에서는 켜 둔 값이 있어도 화면을 붙잡지 않는다. */
        val isKeepScreenOnToggleVisible: Boolean
            get() = phase == TimerPhase.RUNNING || phase == TimerPhase.PAUSED || phase == TimerPhase.BREAK

        val isPausedLabelVisible: Boolean get() = phase == TimerPhase.PAUSED

        /** 끝나는 시각은 끝이 정해진 세션만 갖고, 정지 중에는 그 값이 계속 밀린다. */
        val isEndsAtLabelVisible: Boolean
            get() = phase == TimerPhase.RUNNING && session?.plannedMillis != null

        /** 모드 선택은 준비 상태에서만 받는다 — 시작한 뒤에는 흐른 시간을 옮길 축이 없다. */
        val isModePickerVisible: Boolean get() = phase == TimerPhase.READY

        val isDurationEditable: Boolean
            get() = phase == TimerPhase.READY && mode != TimerMode.STOPWATCH

        /**
         * 나가기를 물을 상태인가 — 집중이 흐르는 중에만 묻는다. 준비에는 끝낼 세션이 없고, 완료는 이미
         * 끝났으며, 휴식은 남길 구간이 없어 나가도 잃는 것이 없다(문구의 '계속 집중'·'1분 미만'도
         * 휴식에선 거짓말이다). 물을지 판정하는 것은 [isExitDialogVisible]을 세우는 쪽이다.
         */
        val isExitConfirmRequired: Boolean
            get() = phase == TimerPhase.RUNNING || phase == TimerPhase.PAUSED

        val isSubtasksVisible: Boolean
            get() = phase == TimerPhase.READY || phase == TimerPhase.RUNNING || phase == TimerPhase.PAUSED

        /**
         * 완료는 미완료 아래, 완료끼리는 나중에 완료한 것이 위. 완료 시각이 없는 행은 순서를 판정할
         * 근거가 없어 맨 아래로 간다 — 홈과 수정 시트도 같은 기준을 쓴다.
         */
        val orderedSubtasks: List<Subtask>
            get() = task?.subtasks.orEmpty().sortedWith(
                compareBy<Subtask> { it.isDone }
                    .thenByDescending(nullsFirst<Instant>()) { it.completedAt },
            )
    }

    sealed interface Intent : BaseContract.Intent {

        data class Enter(val taskId: String) : Intent

        data class PickDuration(val minutes: Int) : Intent

        data class PickMode(val mode: TimerMode) : Intent

        data object Start : Intent

        data object Pause : Intent

        data object Resume : Intent

        data object StartBreak : Intent

        data class ToggleSubtask(val id: String) : Intent

        data object CompleteTask : Intent

        /** 완료하지 않고 끝내기 — 할 일의 상태를 건드리지 않는다. */
        data object EndSession : Intent

        /** 화면을 떠나겠다는 요청(back) — 물을 상태면 확인을 띄우고 아니면 그대로 끝낸다. */
        data object RequestExit : Intent

        data object DismissExitDialog : Intent

        data object ToggleKeepScreenOn : Intent

        /**
         * 초기화·추가 집중·휴식 끝내기가 한 갈래다 — 셋 다 세션을 버리고 준비로 간다.
         * 고른 길이와 모드는 남긴다: 되돌리면 사용자가 방금 고른 값을 다시 골라야 한다.
         */
        data object BackToReady : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class TaskLoaded(val task: Task?) : Event

        data class SessionChanged(val session: TimerSession?, val nowElapsed: Long) : Event

        data class DurationPicked(val minutes: Int) : Event

        data class ExitDialogToggled(val isVisible: Boolean) : Event

        data class ModePicked(val mode: TimerMode) : Event

        data class KeepScreenOnToggled(val isOn: Boolean) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect

        data class ShowSnackbar(val message: UiText) : SideEffect
    }
}
