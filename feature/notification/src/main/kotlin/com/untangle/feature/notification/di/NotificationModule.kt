package com.untangle.feature.notification.di

import com.untangle.feature.notification.ReminderNotifier
import com.untangle.feature.notification.SystemReminderNotifier
import com.untangle.feature.notification.SystemTaskAlarmScheduler
import com.untangle.feature.notification.TaskAlarmScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class NotificationModule {

    @Binds
    abstract fun bindTaskAlarmScheduler(impl: SystemTaskAlarmScheduler): TaskAlarmScheduler

    @Binds
    abstract fun bindReminderNotifier(impl: SystemReminderNotifier): ReminderNotifier
}
