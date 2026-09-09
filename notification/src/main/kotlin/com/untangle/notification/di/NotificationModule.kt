package com.untangle.notification.di

import com.untangle.notification.SystemTaskAlarmScheduler
import com.untangle.notification.TaskAlarmScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class NotificationModule {

    @Binds
    abstract fun bindTaskAlarmScheduler(impl: SystemTaskAlarmScheduler): TaskAlarmScheduler
}
