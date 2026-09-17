package com.untangle.feature.timer.presentation

import com.untangle.core.common.base.BaseContract
import com.untangle.feature.timer.domain.model.TimerPhase
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.domain.model.Subtask
import com.untangle.feature.timer.domain.model.Task
import com.untangle.feature.timer.domain.model.phase
import com.untangle.feature.timer.domain.model.remainingMillis
import java.time.Instant

internal const val MILLIS_PER_MINUTE = 60_000L

internal val DURATION_MINUTES = 5..180

internal const val BREAK_MINUTES = 5

internal interface TimerContract {

    data class State(
        /** null = 할 일을 아직 읽지 못한 구간. 로딩 여부와 내용이 한 값이라 둘이 어긋나지 않는다. */
        val task: Task? = null,
        val durationMinutes: Int = 25,
        val session: TimerSession? = null,
        val nowElapsed: Long = 0L,
    ) : BaseContract.State {

        val isLoading: Boolean get() = task == null

        val title: String get() = task?.title.orEmpty()

        val phase: TimerPhase get() = session.phase(nowElapsed)

        val remainingMillis: Long
            get() = session?.remainingMillis(nowElapsed) ?: (durationMinutes * MILLIS_PER_MINUTE)

        /** 링이 채우는 것은 경과 비율이다 — 남은 비율이 아니다. */
        val elapsedFraction: Float
            get() {
                val planned = session?.plannedMillis?.takeIf { it > 0L } ?: return 0f
                return ((planned - remainingMillis).toFloat() / planned).coerceIn(0f, 1f)
            }

        val isCompleteChipVisible: Boolean get() = phase == TimerPhase.READY

        val isPausedLabelVisible: Boolean get() = phase == TimerPhase.PAUSED

        /**
         * 나가기 확인 — 집중이 흐르는 중에만 묻는다. 준비에는 끝낼 세션이 없고, 완료는 이미 끝났으며,
         * 휴식은 남길 구간이 없어 나가도 잃는 것이 없다(문구의 '계속 집중'·'1분 미만'도 휴식에선 거짓말이다).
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
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateBack : SideEffect
    }
}
