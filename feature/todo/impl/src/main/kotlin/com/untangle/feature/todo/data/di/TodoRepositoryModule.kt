package com.untangle.feature.todo.data.di

import com.untangle.core.cache.CacheCleaner
import com.untangle.feature.todo.data.repository.EditingActivityRepositoryImpl
import com.untangle.feature.todo.data.repository.ReportRepositoryImpl
import com.untangle.feature.todo.data.repository.TodoRepositoryImpl
import com.untangle.feature.todo.domain.repository.EditingActivityRepository
import com.untangle.feature.todo.domain.repository.ReportRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.data.local.TodoPreferencesDataSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal abstract class TodoRepositoryModule {

    @Binds
    abstract fun bindTodoRepository(impl: TodoRepositoryImpl): TodoRepository

    @Binds
    abstract fun bindReportRepository(impl: ReportRepositoryImpl): ReportRepository

    @Binds
    abstract fun bindEditingActivityRepository(impl: EditingActivityRepositoryImpl): EditingActivityRepository

    @Binds
    @IntoSet
    abstract fun bindCacheCleaner(impl: TodoPreferencesDataSource): CacheCleaner
}
