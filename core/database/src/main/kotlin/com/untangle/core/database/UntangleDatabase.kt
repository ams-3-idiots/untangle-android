package com.untangle.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.FocusRecordEntity
import com.untangle.core.database.model.TaskEntity

@Database(
    entities = [
        TaskEntity::class,
        FocusRecordEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
internal abstract class UntangleDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    abstract fun focusRecordDao(): FocusRecordDao
}
