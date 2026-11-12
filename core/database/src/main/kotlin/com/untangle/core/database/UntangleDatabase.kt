package com.untangle.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.untangle.core.database.dao.EngagementDao
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.FocusRecordUploadStateDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.dao.TaskSyncStateDao
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.model.EngagementActivityEntity
import com.untangle.core.database.model.EngagementCursorEntity
import com.untangle.core.database.model.EngagementEventEntity
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventSyncStateEntity
import com.untangle.core.database.model.FocusRecordEntity
import com.untangle.core.database.model.FocusRecordUploadStateEntity
import com.untangle.core.database.model.TaskDropStateEntity
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.model.TaskSyncStateEntity

@Database(
    entities = [
        TaskEntity::class,
        FocusRecordEntity::class,
        TaskSyncStateEntity::class,
        FocusRecordUploadStateEntity::class,
        TaskDropStateEntity::class,
        EngagementEventEntity::class,
        EngagementCursorEntity::class,
        EngagementActivityEntity::class,
        EventEntity::class,
        EventSyncStateEntity::class,
        CalendarLinkEntity::class,
    ],
    version = 17,
    exportSchema = true,
)
internal abstract class UntangleDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    abstract fun focusRecordDao(): FocusRecordDao

    abstract fun taskSyncStateDao(): TaskSyncStateDao

    abstract fun focusRecordUploadStateDao(): FocusRecordUploadStateDao

    abstract fun engagementDao(): EngagementDao

    abstract fun eventDao(): EventDao
}
