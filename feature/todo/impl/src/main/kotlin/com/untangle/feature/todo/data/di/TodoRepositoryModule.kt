package com.untangle.feature.todo.data.di

import com.untangle.core.cache.CacheCleaner
import com.untangle.feature.todo.data.repository.FeedbackRepositoryImpl
import com.untangle.feature.todo.data.repository.TodoRepositoryImpl
import com.untangle.feature.todo.domain.repository.FeedbackRepository
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.data.local.TodoPreferencesDataSource
import dagger.Provides
import com.untangle.core.datastore.PreferencesStoreFactory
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
    abstract fun bindFeedbackRepository(impl: FeedbackRepositoryImpl): FeedbackRepository

    companion object {
        @Provides
        @IntoSet
        fun provideCacheCleaner(
            impl: TodoPreferencesDataSource,
            factory: PreferencesStoreFactory,
        ): CacheCleaner = factory.recoverableCleaner(TodoPreferencesDataSource.FILE, impl)
    }
}
