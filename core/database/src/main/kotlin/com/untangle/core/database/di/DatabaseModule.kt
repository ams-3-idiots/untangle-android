package com.untangle.core.database.di

import android.content.Context
import androidx.room.Room
import com.untangle.core.database.UntangleDatabase
import com.untangle.core.database.dao.NoteDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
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
    ): UntangleDatabase = Room.databaseBuilder(
        context,
        UntangleDatabase::class.java,
        DATABASE_NAME,
    ).build()

    @Provides
    fun provideNoteDao(database: UntangleDatabase): NoteDao = database.noteDao()

    private const val DATABASE_NAME = "untangle-database"
}
