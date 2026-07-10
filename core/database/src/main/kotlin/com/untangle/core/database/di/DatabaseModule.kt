package com.untangle.core.database.di

import android.content.Context
import androidx.room.Room
import com.untangle.core.database.UntangleDatabase
import com.untangle.core.database.dao.NoteDao
import com.untangle.core.database.dao.TaskDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Hilt wiring for the Room layer: provides the [UntangleDatabase] singleton and
 * each DAO. Future tables add another `@Provides` DAO accessor here.
 */
@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {

    @Provides
    @Singleton
    fun provideUntangleDatabase(
        @ApplicationContext context: Context,
        // Lazy self-reference used by the seed callback (see SeedDatabaseCallback):
        // breaks the DB → callback → DB construction cycle without eager access.
        database: Provider<UntangleDatabase>,
    ): UntangleDatabase = Room.databaseBuilder(
        context,
        UntangleDatabase::class.java,
        DATABASE_NAME,
    )
        .addCallback(SeedDatabaseCallback(database))
        // Dev stage: no hand-written migrations. Bumping the DB version wipes and
        // recreates (which re-triggers onCreate → re-seeds). Revisit before ship.
        .fallbackToDestructiveMigration(dropAllTables = true)
        .build()

    @Provides
    fun provideNoteDao(database: UntangleDatabase): NoteDao = database.noteDao()

    @Provides
    fun provideTaskDao(database: UntangleDatabase): TaskDao = database.taskDao()

    private const val DATABASE_NAME = "untangle-database"
}
