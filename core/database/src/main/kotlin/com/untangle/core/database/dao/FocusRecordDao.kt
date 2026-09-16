package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.untangle.core.database.model.FocusRecordEntity

@Dao
interface FocusRecordDao {

    @Insert
    suspend fun insert(record: FocusRecordEntity)

    @Query("SELECT * FROM focus_records WHERE task_id = :taskId ORDER BY started_at")
    suspend fun getByTask(taskId: String): List<FocusRecordEntity>
}
