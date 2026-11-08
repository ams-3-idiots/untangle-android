package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventSyncSnapshot
import com.untangle.core.database.model.EventSyncStateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Dao
abstract class EventDao {

    /** 표에는 이번 기간의 회차만 남는다. 지운 뒤 아직 넣지 않은 상태는 Flow로 나가지 않는다. */
    @Transaction
    open suspend fun replaceRange(state: EventSyncStateEntity, events: List<EventEntity>) {
        deleteAllEvents()
        insertEvents(events)
        upsertSyncState(state)
    }

    @Query(
        "SELECT * FROM event WHERE begin_millis < :endMillis AND end_millis > :startMillis " +
            "ORDER BY begin_millis, event_id",
    )
    abstract fun observeOverlapping(startMillis: Long, endMillis: Long): Flow<List<EventEntity>>

    /** 맞춘 적이 없으면 null이다. 두 표를 따로 관찰해 합치면 새 기간과 옛 회차가 섞여 나간다. */
    fun observeSyncSnapshot(): Flow<EventSyncSnapshot?> = observeSyncState().map { getSyncSnapshot() }

    @Query("SELECT * FROM event_sync_state WHERE id = 0")
    abstract fun observeSyncState(): Flow<EventSyncStateEntity?>

    @Transaction
    internal open suspend fun getSyncSnapshot(): EventSyncSnapshot? =
        getSyncState()?.let { state -> EventSyncSnapshot(state, getAllEvents()) }

    @Query("DELETE FROM event")
    internal abstract suspend fun deleteAllEvents()

    @Insert
    internal abstract suspend fun insertEvents(events: List<EventEntity>)

    @Upsert
    internal abstract suspend fun upsertSyncState(state: EventSyncStateEntity)

    @Query("SELECT * FROM event_sync_state WHERE id = 0")
    internal abstract suspend fun getSyncState(): EventSyncStateEntity?

    @Query("SELECT * FROM event ORDER BY begin_millis, event_id")
    internal abstract suspend fun getAllEvents(): List<EventEntity>
}
