package com.untangle.feature.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.untangle.core.deeplink.PlanLinks
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

internal const val EXTRA_REMINDER_SCHEDULED_AT = "scheduled_at_ms"

internal class TaskAlarmReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    internal interface Deps {
        fun reminderPublisher(): ReminderPublisher

        fun planLinks(): PlanLinks
    }

    override fun onReceive(context: Context, intent: Intent) {
        val data = intent.data ?: return
        if (!intent.hasExtra(EXTRA_REMINDER_SCHEDULED_AT)) return
        val scheduledAt = intent.getLongExtra(EXTRA_REMINDER_SCHEDULED_AT, 0L)
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java)
        val taskId = deps.planLinks().taskIdOf(data) ?: return
        val pending = goAsync()
        deps.reminderPublisher().publishAsync(taskId, scheduledAt, onDone = pending::finish)
    }
}
