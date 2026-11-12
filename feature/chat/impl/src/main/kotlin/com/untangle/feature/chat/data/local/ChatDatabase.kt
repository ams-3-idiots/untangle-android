package com.untangle.feature.chat.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// v1은 출시되지 않아 ChatDatabaseModule이 파괴적으로 재생성한다. v2가 첫 출시 스키마라 이후 version을
// 올릴 때는 Migration을 함께 싣는다 — 없으면 Room이 IllegalStateException으로 멈춘다.
@Database(
    entities = [ChatPointerEntity::class, ChatMessageEntity::class, ChatProposalResultEntity::class],
    version = 4,
    exportSchema = true,
)
internal abstract class ChatDatabase : RoomDatabase() {
    abstract fun conversationDao(): ChatDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `chat_proposal_results` (`proposal_id` TEXT NOT NULL, " +
                        "`session_id` TEXT NOT NULL, `decision` TEXT NOT NULL, `apply_status` TEXT, `applied_item_id` TEXT, " +
                        "`apply_error_code` TEXT, PRIMARY KEY(`proposal_id`))",
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `chat_proposal_results` ADD COLUMN `applied_event_id` INTEGER")
                db.execSQL("ALTER TABLE `chat_proposal_results` ADD COLUMN `applied_original_start` INTEGER")
            }
        }
    }
}
