package com.untangle.feature.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** 시각이 되어 시스템이 앱을 깨우는 자리. 알람의 `PendingIntent` 가 가리키는 컴포넌트다. */
internal class TaskAlarmReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    internal interface Deps {
        fun reminderPublisher(): ReminderPublisher
    }

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = taskIdFromReminderUri(intent.data) ?: return
        val publisher = EntryPointAccessors
            .fromApplication(context.applicationContext, Deps::class.java)
            .reminderPublisher()
        val pending = goAsync()
        publisher.publishAsync(taskId, onDone = pending::finish)
    }
}
