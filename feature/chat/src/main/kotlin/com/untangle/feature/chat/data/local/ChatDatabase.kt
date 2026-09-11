package com.untangle.feature.chat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [ChatSessionEntity::class, ChatMessageEntity::class], version = 1, exportSchema = true)
internal abstract class ChatDatabase : RoomDatabase() {
    abstract fun conversationDao(): ChatConversationDao
}
