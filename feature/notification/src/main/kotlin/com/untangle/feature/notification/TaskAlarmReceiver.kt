package com.untangle.feature.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 시각이 되어 시스템이 앱을 깨우는 자리. 알람의 `PendingIntent` 가 가리키는 컴포넌트다. */
internal class TaskAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        // TODO(#315): 알림 채널·게시·계측 — 게시 직전 행 재검사 포함
    }
}
