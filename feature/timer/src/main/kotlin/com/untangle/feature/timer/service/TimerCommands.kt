package com.untangle.feature.timer.service

import android.content.Context
import com.untangle.feature.timer.domain.model.TimerMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** 화면과 알림이 같은 지점으로 들어온다 — 세션을 바꾸는 통로가 서비스 하나여야 두 표면이 갈리지 않는다. */
internal class TimerCommands @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun start(taskId: String, durationMillis: Long, mode: TimerMode) {
        context.startForegroundService(
            timerCommandIntent(context, ACTION_START)
                .putExtra(EXTRA_TASK_ID, taskId)
                .putExtra(EXTRA_DURATION_MILLIS, durationMillis)
                .putExtra(EXTRA_MODE, mode.name),
        )
    }

    fun pause() = send(ACTION_PAUSE)

    fun resume() = send(ACTION_RESUME)

    /** 체크된 하위 작업에 귀속시켜 구간을 확정한다. */
    fun check(subtaskId: String) {
        context.startForegroundService(
            timerCommandIntent(context, ACTION_CHECK).putExtra(EXTRA_TASK_ID, subtaskId),
        )
    }

    /** 마지막 구간을 할 일 자신에게 귀속시켜 저장하고 세션을 내린다. */
    fun finish() = send(ACTION_FINISH)

    /** 저장하지 않고 세션을 버린다. */
    fun discard() = send(ACTION_DISCARD)

    private fun send(action: String) {
        context.startForegroundService(timerCommandIntent(context, action))
    }
}
