package com.untangle.sync.data.di

import com.untangle.core.database.TaskFlusher
import com.untangle.sync.TaskSync
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

// TaskSync가 TaskFlusher를 상속하면 core:database를 모르는 app이 TaskSync를 컴파일하지 못한다.
@Module
@InstallIn(SingletonComponent::class)
internal object SyncFlushModule {

    @Provides
    fun provideTaskFlusher(taskSync: TaskSync): TaskFlusher = TaskFlusher(taskSync::flushPending)
}
