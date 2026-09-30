package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Upsert
import com.untangle.core.database.model.FocusRecordUploadStateEntity

@Dao
interface FocusRecordUploadStateDao {

    @Upsert
    suspend fun upsert(state: FocusRecordUploadStateEntity)
}
