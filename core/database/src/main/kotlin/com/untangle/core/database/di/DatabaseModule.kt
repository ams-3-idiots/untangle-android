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
    ): UntangleDatabase = buildUntangleDatabase(context, DATABASE_NAME)

    @Provides
    fun provideTaskDao(database: UntangleDatabase): TaskDao = database.taskDao()

    private const val DATABASE_NAME = "untangle-database"
}

/**
 * Destructive recreation is allowed **only** from the pre-release schema versions (1..5): a device
 * still holding one of those is an internal test install, and its rows carry no value.
 *
 * From version 6 on, `tasks` is the only copy of the user's data — todo is offline-only and Auto
 * Backup is disabled, so nothing restores what a silent wipe removes. Opening such a database at a
 * higher version without a matching [androidx.room.migration.Migration] therefore fails loudly with
 * `IllegalStateException` instead of dropping and recreating the table. A version bump past 6 must
 * ship a migration.
 *
 * Kept separate from the `@Provides` above so tests exercise this policy rather than a copy of it.
 */
internal fun buildUntangleDatabase(
    context: Context,
    name: String,
): UntangleDatabase = Room.databaseBuilder(
    context,
    UntangleDatabase::class.java,
    name,
)
    .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1, 2, 3, 4, 5)
    .build()
