package com.untangle.feature.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

internal class TaskAlarmReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    internal interface Deps {
        fun reminderPublisher(): ReminderPublisher
    }

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = taskIdFromReminderUri(intent.data) ?: return
        if (!intent.hasExtra(EXTRA_REMINDER_SCHEDULED_AT)) return
        val scheduledAt = intent.getLongExtra(EXTRA_REMINDER_SCHEDULED_AT, 0L)
        val publisher = EntryPointAccessors
            .fromApplication(context.applicationContext, Deps::class.java)
            .reminderPublisher()
        val pending = goAsync()
        publisher.publishAsync(taskId, scheduledAt, onDone = pending::finish)
    }
}

internal const val EXTRA_REMINDER_SCHEDULED_AT = "scheduled_at_ms"
