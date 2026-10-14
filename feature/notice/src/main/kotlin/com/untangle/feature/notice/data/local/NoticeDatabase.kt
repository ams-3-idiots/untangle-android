package com.untangle.feature.notice.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [NoticeEntity::class, NoticeFetchStateEntity::class],
    version = 1,
    exportSchema = true,
)
internal abstract class NoticeDatabase : RoomDatabase() {
    abstract fun noticeDao(): NoticeDao
}
