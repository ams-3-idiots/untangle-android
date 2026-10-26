package com.untangle.feature.chat.data.di

import android.content.Context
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
    fun providesChatDatabase(@ApplicationContext context: Context): ChatDatabase =
        Room.databaseBuilder(context, ChatDatabase::class.java, "untangle_chat.db")
            .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1)
            .addMigrations(ChatDatabase.MIGRATION_2_3)
            .build()

    @Provides
    fun providesChatConversationDao(db: ChatDatabase): ChatConversationDao = db.conversationDao()
}
