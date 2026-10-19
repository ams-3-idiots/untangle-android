package com.untangle.core.database

import android.util.Log
import androidx.room.withTransaction
import com.untangle.core.cache.CacheCleaner

internal class TaskDataCleaner(private val database: UntangleDatabase) : CacheCleaner {

    override suspend fun clear() {
        runCatching {
            database.withTransaction {
                database.taskDao().deleteAll()
                database.focusRecordDao().deleteAll()
            }
        }.onFailure { Log.w(TAG, "task data wipe failed", it) }
    }

    private companion object {
        const val TAG = "UntangleDatabase"
    }
}
