package com.untangle.feature.timer.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.feature.timer.domain.model.TimerPhase
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.domain.model.Subtask
import com.untangle.feature.timer.domain.model.Task
import com.untangle.feature.timer.domain.model.phase
import com.untangle.feature.timer.domain.model.remainingMillis

internal const val MILLIS_PER_MINUTE = 60_000L

internal val DURATION_MINUTES = 5..180

internal const val BREAK_MINUTES = 5

internal interface TimerContract {

    data class State(
        val loading: Boolean = true,
        val title: String = "",
        val subtasks: List<Subtask> = emptyList(),
        val checkedOrder: List<String> = emptyList(),
        val durationMinutes: Int = 25,
        val session: TimerSession? = null,
        val nowElapsed: Long = 0L,
    ) : BaseContract.State {

        val phase: TimerPhase get() = session.phase(nowElapsed)

        val remainingMillis: Long
            get() = session?.remainingMillis(nowElapsed) ?: (durationMinutes * MILLIS_PER_MINUTE)

        /** 링이 채우는 것은 경과 비율이다 — 남은 비율이 아니다. */
        val elapsedFraction: Float
            get() {
                val planned = session?.plannedMillis?.takeIf { it > 0L } ?: return 0f
                return ((planned - remainingMillis).toFloat() / planned).coerceIn(0f, 1f)
            }

        val showCompleteChip: Boolean get() = phase == TimerPhase.READY

        val showPausedLabel: Boolean get() = phase == TimerPhase.PAUSED

        val showSubtasks: Boolean
            get() = phase == TimerPhase.READY || phase == TimerPhase.RUNNING || phase == TimerPhase.PAUSED

        /**
         * 완료는 미완료 아래, 완료끼리는 나중에 체크한 것이 위. 세션 전부터 완료였던 항목은
         * [checkedOrder]에 없어 완료 구간의 맨 아래로 간다.
         */
        val orderedSubtasks: List<Subtask>
            get() = subtasks.sortedBy { subtask ->
                if (!subtask.isDone) -1 else checkedOrder.size - checkedOrder.indexOf(subtask.id)
            }
    }

    sealed interface Intent : BaseContract.Intent {

        data class Enter(val taskId: String) : Intent

        data class PickDuration(val minutes: Int) : Intent

        data object Start : Intent

        data object Pause : Intent

        data object Resume : Intent

        data object StartBreak : Intent

        data class ToggleSubtask(val id: String) : Intent

        data object CompleteTask : Intent

        /** 완료하지 않고 끝내기 — 할 일의 상태를 건드리지 않는다. */
        data object EndSession : Intent

        /**
         * 초기화·추가 집중·휴식 끝내기가 한 갈래다 — 셋 다 세션을 버리고 준비로 간다.
         * 고른 길이는 남긴다: 되돌리면 사용자가 방금 고른 값을 다시 골라야 한다.
         */
        data object BackToReady : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class TaskLoaded(val task: Task?) : Event

        data class SessionChanged(val session: TimerSession?, val nowElapsed: Long) : Event

        data class DurationPicked(val minutes: Int) : Event

        data class SubtaskChecked(val id: String, val checked: Boolean) : Event

        data object SessionStarted : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect
    }
}
