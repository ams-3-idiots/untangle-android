package com.untangle.feature.chat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

// version 1 — 다음 스키마 변경부터 core:database와 같은 정책(6 이상 = Migration 필수)을 따른다.
@Database(entities = [ChatSessionEntity::class, ChatMessageEntity::class], version = 1, exportSchema = true)
internal abstract class ChatDatabase : RoomDatabase() {
    abstract fun conversationDao(): ChatConversationDao
}
