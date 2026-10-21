package com.untangle.core.database

import androidx.room.withTransaction
import com.untangle.core.cache.CacheCleaner

internal class TaskDataCleaner(private val database: UntangleDatabase) : CacheCleaner {

    override suspend fun clear() {
        database.withTransaction {
            database.taskDao().deleteAll()
            database.focusRecordDao().deleteAll()
        }
    }
}
