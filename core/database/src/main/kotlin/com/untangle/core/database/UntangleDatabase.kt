package com.untangle.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.dao.TimerSessionDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.model.TimerSessionEntity

@Database(
    entities = [
        TaskEntity::class,
        TimerSessionEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
internal abstract class UntangleDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun timerSessionDao(): TimerSessionDao
}
