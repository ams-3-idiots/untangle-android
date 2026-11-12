package com.untangle.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventKey
import com.untangle.core.database.model.EventKeyAndContentHash
import com.untangle.core.database.model.EventSyncSnapshot
import com.untangle.core.database.model.EventSyncStateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Dao
abstract class EventDao {

    @Query(
        "SELECT * FROM event WHERE calendar_id = :calendarId AND begin_millis < :endMillis " +
            "AND end_millis > :startMillis ORDER BY begin_millis, event_id",
    )
    abstract fun observeEventsOverlapping(
        startMillis: Long,
        endMillis: Long,
        calendarId: Long,
    ): Flow<List<EventEntity>>

    /** 맞춘 적이 없으면 null이다. 두 표를 따로 관찰해 합치면 새 기간과 옛 회차가 섞여 나간다. */
    fun observeSyncSnapshot(): Flow<EventSyncSnapshot?> = observeSyncState().map { getSyncSnapshot() }

    @Query("SELECT * FROM event_sync_state WHERE id = ${EventSyncStateEntity.SINGLE_ROW_ID}")
    abstract fun observeSyncState(): Flow<EventSyncStateEntity?>

    @Query("SELECT * FROM event_sync_state WHERE id = ${EventSyncStateEntity.SINGLE_ROW_ID}")
    abstract suspend fun getSyncState(): EventSyncStateEntity?

    @Query("SELECT * FROM calendar_link WHERE id = ${CalendarLinkEntity.SINGLE_ROW_ID}")
    abstract fun observeCalendarLink(): Flow<CalendarLinkEntity?>

    @Query("SELECT * FROM calendar_link WHERE id = ${CalendarLinkEntity.SINGLE_ROW_ID}")
    abstract suspend fun getLinkedCalendar(): CalendarLinkEntity?

    @Query("SELECT event_id, original_start_millis, content_hash FROM event")
    abstract suspend fun getKeysAndContentHashes(): List<EventKeyAndContentHash>

    /** 실제로 바뀐 행과 지울 키만 넘긴다. 같은 값을 다시 써도 Room은 표가 바뀐 것으로 보고 Flow를 다시 방출한다. */
    @Transaction
    open suspend fun applyChangedEvents(
        upserted: List<EventEntity>,
        removed: List<EventKey>,
        syncState: EventSyncStateEntity,
    ) {
        if (removed.isNotEmpty()) deleteEvents(removed)
        if (upserted.isNotEmpty()) upsertEvents(upserted)
        upsertSyncState(syncState)
    }

    /** 표에는 넘긴 회차만 남는다. 지운 뒤 아직 넣지 않은 상태는 Flow로 나가지 않는다. */
    @Transaction
    open suspend fun replaceAllEvents(events: List<EventEntity>, syncState: EventSyncStateEntity) {
        deleteAllEvents()
        upsertEvents(events)
        upsertSyncState(syncState)
    }

    @Transaction
    open suspend fun clearEventsAndSyncState() {
        deleteAllEvents()
        deleteSyncState()
    }

    @Transaction
    internal open suspend fun getSyncSnapshot(): EventSyncSnapshot? =
        getSyncState()?.let { state -> EventSyncSnapshot(state, getAllEventsInKeyOrder()) }

    @Query("SELECT * FROM event ORDER BY event_id, original_start_millis")
    internal abstract suspend fun getAllEventsInKeyOrder(): List<EventEntity>

    @Upsert
    internal abstract suspend fun upsertEvents(events: List<EventEntity>)

    @Delete(entity = EventEntity::class)
    internal abstract suspend fun deleteEvents(keys: List<EventKey>)

    @Query("DELETE FROM event")
    internal abstract suspend fun deleteAllEvents()

    @Upsert
    internal abstract suspend fun upsertSyncState(state: EventSyncStateEntity)

    @Query("DELETE FROM event_sync_state")
    internal abstract suspend fun deleteSyncState()

    @Upsert
    abstract suspend fun upsertCalendarLink(link: CalendarLinkEntity)

    @Query("DELETE FROM calendar_link")
    abstract suspend fun deleteCalendarLink()
}
