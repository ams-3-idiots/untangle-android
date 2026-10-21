package com.untangle.feature.chat.data.di

import android.content.Context
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.cache.StoreRecovery
import com.untangle.feature.chat.data.local.ChatHistoryCleaner
import dagger.multibindings.IntoSet
import java.io.File
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Room
import com.untangle.feature.chat.data.local.ChatConversationDao
import com.untangle.feature.chat.data.local.ChatDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object ChatDatabaseModule {

    @Provides
    @Singleton
    fun providesChatDatabase(
        @ApplicationContext context: Context,
        recovery: StoreRecovery,
    ): ChatDatabase =
        Room.databaseBuilder(context, ChatDatabase::class.java, DATABASE_NAME)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    recovery.throwIfResetFailed(context.getDatabasePath(DATABASE_NAME))
                }
            })
            .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1)
            .build()

    @Provides
    fun providesChatConversationDao(db: ChatDatabase): ChatConversationDao = db.conversationDao()
    @Provides
    @IntoSet
    fun provideCacheCleaner(
        @ApplicationContext context: Context,
        impl: ChatHistoryCleaner,
        recovery: StoreRecovery,
    ): CacheCleaner = recovery.cleaner(
        DATABASE_NAME,
        listOf("", "-wal", "-shm", "-journal").map { File(context.getDatabasePath(DATABASE_NAME).path + it) },
        impl,
    )

    private const val DATABASE_NAME = "untangle_chat.db"

}
