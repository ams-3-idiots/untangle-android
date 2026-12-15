package com.untangle.feature.timer.data.di

import com.untangle.feature.timer.data.repository.FocusActivityRepositoryImpl
import com.untangle.feature.timer.data.repository.FocusRecordRepositoryImpl
import com.untangle.feature.timer.data.repository.SessionRepositoryImpl
import com.untangle.feature.timer.data.repository.TaskRepositoryImpl
import com.untangle.feature.timer.domain.repository.FocusActivityRepository
import com.untangle.feature.timer.domain.repository.FocusRecordRepository
import com.untangle.feature.timer.domain.repository.SessionRepository
import com.untangle.feature.timer.domain.repository.TaskRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal abstract class TimerRepositoryModule {

    @Binds
    abstract fun bindSessionRepository(impl: SessionRepositoryImpl): SessionRepository

    @Binds
    abstract fun bindTaskRepository(impl: TaskRepositoryImpl): TaskRepository

    @Binds
    abstract fun bindFocusRecordRepository(impl: FocusRecordRepositoryImpl): FocusRecordRepository

    @Binds
    abstract fun bindFocusActivityRepository(impl: FocusActivityRepositoryImpl): FocusActivityRepository
}
