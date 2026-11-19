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
        "SELECT * FROM event WHERE is_retained = 0 AND calendar_id = :calendarId AND begin_millis < :endMillis " +
            "AND end_millis > :startMillis ORDER BY begin_millis, event_id",
    )
    abstract fun observeEventsOverlapping(
        startMillis: Long,
        endMillis: Long,
        calendarId: Long,
    ): Flow<List<EventEntity>>

    /** 연동을 끌 때 남긴 회차는 연결·맞춘 기간과 관계없이 읽는다. */
    @Query(
        "SELECT * FROM event WHERE is_retained = 1 AND begin_millis < :endMillis " +
            "AND end_millis > :startMillis ORDER BY begin_millis, event_id",
    )
    abstract fun observeRetainedEventsOverlapping(startMillis: Long, endMillis: Long): Flow<List<EventEntity>>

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

    // 남긴 행은 짝짓기에서 빠진다: 지우지 않고, 같은 키를 다시 읽으면 없던 키로 보고 새 행으로 덮는다.
    @Query("SELECT event_id, original_start_millis, content_hash FROM event WHERE is_retained = 0")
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

    @Transaction
    open suspend fun clearEventsAndSyncState() {
        deleteLiveEvents()
        deleteSyncState()
    }

    @Transaction
    open suspend fun applyChangedEventsIfLinked(
        expectedLink: CalendarLinkEntity,
        expectedState: EventSyncStateEntity?,
        upserted: List<EventEntity>,
        removed: List<EventKey>,
        syncState: EventSyncStateEntity,
        currentLink: CalendarLinkEntity,
    ): Boolean {
        if (getLinkedCalendar() != expectedLink || getSyncState() != expectedState) return false
        if (currentLink != expectedLink) upsertCalendarLink(currentLink)
        applyChangedEvents(upserted, removed, syncState)
        return true
    }

    @Transaction
    open suspend fun clearEventsAndSyncStateIfUnlinked() {
        if (getLinkedCalendar() == null) clearEventsAndSyncState()
    }

    /**
     * 연동 끄기. [keepStartedBeforeMillis]가 null이면 맞춘 회차를 모두 지우고, 아니면 그 시각부터 시작하는 회차만 지우고
     * 나머지를 남긴 행으로 바꾼다. 앞서 남긴 행은 어느 쪽이든 그대로다. 연결 행과 함께 한 트랜잭션이라 맞추기가 그 사이를 보지 않는다.
     */
    @Transaction
    open suspend fun unlinkCalendar(keepStartedBeforeMillis: Long?) {
        val color = getSyncState()?.calendarColor
        deleteCalendarLink()
        deleteSyncState()
        if (keepStartedBeforeMillis == null) {
            deleteLiveEvents()
        } else {
            deleteLiveEventsStartingFrom(keepStartedBeforeMillis)
            retainLiveEvents(color)
        }
    }

    @Transaction
    internal open suspend fun getSyncSnapshot(): EventSyncSnapshot? =
        getSyncState()?.let { state -> EventSyncSnapshot(state, getAllEventsInKeyOrder()) }

    @Query("SELECT * FROM event WHERE is_retained = 0 ORDER BY event_id, original_start_millis")
    internal abstract suspend fun getAllEventsInKeyOrder(): List<EventEntity>

    @Upsert
    internal abstract suspend fun upsertEvents(events: List<EventEntity>)

    @Delete(entity = EventEntity::class)
    internal abstract suspend fun deleteEvents(keys: List<EventKey>)

    @Query("DELETE FROM event")
    internal abstract suspend fun deleteAllEvents()

    @Query("DELETE FROM event WHERE is_retained = 0")
    internal abstract suspend fun deleteLiveEvents()

    @Query("DELETE FROM event WHERE is_retained = 0 AND begin_millis >= :startMillis")
    internal abstract suspend fun deleteLiveEventsStartingFrom(startMillis: Long)

    @Query("UPDATE event SET is_retained = 1, retained_color = :color WHERE is_retained = 0")
    internal abstract suspend fun retainLiveEvents(color: Int?)

    @Upsert
    internal abstract suspend fun upsertSyncState(state: EventSyncStateEntity)

    @Query("DELETE FROM event_sync_state")
    internal abstract suspend fun deleteSyncState()

    @Upsert
    abstract suspend fun upsertCalendarLink(link: CalendarLinkEntity)

    @Query("DELETE FROM calendar_link")
    abstract suspend fun deleteCalendarLink()
}
