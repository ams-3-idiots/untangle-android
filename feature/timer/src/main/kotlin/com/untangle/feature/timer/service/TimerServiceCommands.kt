package com.untangle.feature.timer.service

import android.content.Context
import android.content.Intent

internal fun timerCommandIntent(context: Context, action: String): Intent =
    Intent(context, TimerService::class.java).setAction(action)

internal const val ACTION_START = "com.untangle.feature.timer.START"
internal const val ACTION_PAUSE = "com.untangle.feature.timer.PAUSE"
internal const val ACTION_RESUME = "com.untangle.feature.timer.RESUME"
internal const val ACTION_CHECK = "com.untangle.feature.timer.CHECK"
internal const val ACTION_FINISH = "com.untangle.feature.timer.FINISH"
internal const val ACTION_DISCARD = "com.untangle.feature.timer.DISCARD"

/** 시작에서는 세션의 할 일, 체크에서는 체크된 하위 작업 — 어느 쪽이든 `tasks` 행의 id다. */
internal const val EXTRA_TASK_ID = "task_id"
internal const val EXTRA_DURATION_MILLIS = "duration_millis"

/** 값은 `TimerMode` 이름 — 없으면 포모다. */
internal const val EXTRA_MODE = "mode"
