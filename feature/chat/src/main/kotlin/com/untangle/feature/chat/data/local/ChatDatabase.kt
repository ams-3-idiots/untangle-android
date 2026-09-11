package com.untangle.feature.chat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

// v1은 출시되지 않아 ChatDatabaseModule이 파괴적으로 재생성한다. v2가 첫 출시 스키마라 이후 version을
// 올릴 때는 Migration을 함께 싣는다 — 없으면 Room이 IllegalStateException으로 멈춘다.
@Database(entities = [ChatPointerEntity::class, ChatMessageEntity::class], version = 2, exportSchema = true)
internal abstract class ChatDatabase : RoomDatabase() {
    abstract fun conversationDao(): ChatConversationDao
}
