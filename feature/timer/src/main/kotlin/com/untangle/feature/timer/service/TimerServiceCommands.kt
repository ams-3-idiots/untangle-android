package com.untangle.feature.timer.service

import android.content.Context
import android.content.Intent

internal const val ACTION_START = "com.untangle.feature.timer.START"
internal const val ACTION_PAUSE = "com.untangle.feature.timer.PAUSE"
internal const val ACTION_RESUME = "com.untangle.feature.timer.RESUME"
internal const val ACTION_FINISH = "com.untangle.feature.timer.FINISH"

/** 프로세스가 죽은 뒤 되살아난 세션을 서비스에 다시 얹는다 — 세션은 이미 홀더에 있다. */
internal const val ACTION_RESTORE = "com.untangle.feature.timer.RESTORE"

internal const val EXTRA_TASK_ID = "task_id"
internal const val EXTRA_DURATION_MILLIS = "duration_millis"

internal fun timerCommandIntent(context: Context, action: String): Intent =
    Intent(context, TimerService::class.java).setAction(action)

/** 화면과 알림이 같은 지점으로 들어온다 — 세션을 바꾸는 통로가 서비스 하나여야 두 표면이 갈리지 않는다. */
internal fun Context.sendTimerCommand(action: String) {
    startForegroundService(timerCommandIntent(this, action))
}

internal fun Context.startTimerSession(taskId: String, durationMillis: Long) {
    startForegroundService(
        timerCommandIntent(this, ACTION_START)
            .putExtra(EXTRA_TASK_ID, taskId)
            .putExtra(EXTRA_DURATION_MILLIS, durationMillis),
    )
}
