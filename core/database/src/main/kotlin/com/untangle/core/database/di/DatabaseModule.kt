package com.untangle.core.database.di

import android.content.Context
import androidx.room.Room
import com.untangle.core.database.UntangleDatabase
import com.untangle.core.database.dao.TaskDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {

    @Provides
    @Singleton
    fun provideUntangleDatabase(
        @ApplicationContext context: Context,
    ): UntangleDatabase = Room.databaseBuilder(
        context,
        UntangleDatabase::class.java,
        DATABASE_NAME,
    )
        // Dev stage: a version bump wipes and recreates the database — revisit before ship.
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()

    @Provides
    fun provideTaskDao(database: UntangleDatabase): TaskDao = database.taskDao()

    private const val DATABASE_NAME = "untangle-database"
}
