package com.untangle.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.FocusRecordUploadStateDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.dao.TaskSyncStateDao
import com.untangle.core.database.model.FocusRecordEntity
import com.untangle.core.database.model.FocusRecordUploadStateEntity
import com.untangle.core.database.model.PlannedTimeRefetchEntity
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.model.TaskSyncStateEntity

@Database(
    entities = [
        TaskEntity::class,
        FocusRecordEntity::class,
        TaskSyncStateEntity::class,
        FocusRecordUploadStateEntity::class,
        PlannedTimeRefetchEntity::class,
    ],
    version = 12,
    exportSchema = true,
)
internal abstract class UntangleDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    abstract fun focusRecordDao(): FocusRecordDao

    abstract fun taskSyncStateDao(): TaskSyncStateDao

    abstract fun focusRecordUploadStateDao(): FocusRecordUploadStateDao
}
