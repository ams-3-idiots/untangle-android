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

    fun finish() = send(ACTION_FINISH)

    fun restore() = send(ACTION_RESTORE)

    private fun send(action: String) {
        context.startForegroundService(timerCommandIntent(context, action))
    }
}
