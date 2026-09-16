package com.untangle.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity

@Database(
    entities = [
        TaskEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
internal abstract class UntangleDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
}
