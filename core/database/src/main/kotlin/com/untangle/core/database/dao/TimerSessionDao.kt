package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.untangle.core.database.model.TimerSessionEntity

@Dao
interface TimerSessionDao {
    @Query("SELECT * FROM timer_session WHERE id = ${TimerSessionEntity.SINGLETON_ID}")
    suspend fun get(): TimerSessionEntity?

    @Upsert
    suspend fun upsert(session: TimerSessionEntity)

    @Query("DELETE FROM timer_session")
    suspend fun clear()
}
