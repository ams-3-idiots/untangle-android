package com.untangle.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventKey
import com.untangle.core.database.model.EventKeyAndContentHash
import com.untangle.core.database.model.EventSyncSnapshot
import com.untangle.core.database.model.EventSyncStateEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class EventDaoTest {

    private lateinit var db: UntangleDatabase
    private lateinit var dao: EventDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            UntangleDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.eventDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun replaceAllEvents_leavesOnlyTheNewOccurrencesAndState() = runTest {
        dao.replaceAllEvents(listOf(event(id = 1), event(id = 2)), state(rangeStart = 0))

        val next = state(rangeStart = 100)
        dao.replaceAllEvents(listOf(event(id = 3)), next)

        assertThat(allEventIds()).containsExactly(3L)
        assertThat(dao.getSyncState()).isEqualTo(next)
    }

    @Test
    fun replaceAllEvents_rollsBackTheOccurrencesWhenWritingTheStateFails() = runTest {
        val before = state(rangeStart = 0)
        dao.replaceAllEvents(listOf(event(id = 1)), before)
        rejectSyncStateUpdates()

        val result = runCatching { dao.replaceAllEvents(listOf(event(id = 2)), state(rangeStart = 100)) }

        assertThat(result.isFailure).isTrue()
        assertThat(allEventIds()).containsExactly(1L)
        assertThat(dao.getSyncState()).isEqualTo(before)
    }

    @Test
    fun replaceAllEvents_neverEmitsTheEmptiedTable() = runTest {
        dao.replaceAllEvents(listOf(event(id = 1)), state(rangeStart = 0))

        dao.observeEventsOverlapping(0, Long.MAX_VALUE, calendarId = CALENDAR_ID).test {
            assertThat(awaitItem().map { it.eventId }).containsExactly(1L)

            dao.replaceAllEvents(listOf(event(id = 2)), state(rangeStart = 100))

            assertThat(awaitItem().map { it.eventId }).containsExactly(2L)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun applyChangedEvents_insertsReplacesAndRemovesByKey() = runTest {
        dao.replaceAllEvents(listOf(event(id = 1), event(id = 2), event(id = 3)), state(rangeStart = 0))

        val moved = event(id = 1, begin = 50, end = 60, contentHash = 2)
        val added = event(id = 4)
        dao.applyChangedEvents(
            upserted = listOf(moved, added),
            removed = listOf(EventKey(2, EventEntity.ORIGINAL_START_OF_NON_RECURRING_EVENT)),
            syncState = state(rangeStart = 0),
        )

        val rows = dao.observeEventsOverlapping(0, Long.MAX_VALUE, calendarId = CALENDAR_ID).first()
        assertThat(rows.map { it.eventId }).containsExactly(3L, 4L, 1L).inOrder()
        assertThat(rows.single { it.eventId == 1L }).isEqualTo(moved)
    }

    @Test
    fun applyChangedEvents_movingANonRecurringEventReplacesTheRowInsteadOfDeletingIt() = runTest {
        dao.replaceAllEvents(listOf(event(id = 1, begin = 10, end = 20)), state(rangeStart = 0))
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_delete BEFORE DELETE ON event BEGIN SELECT RAISE(ABORT, 'deleted'); END",
        )

        dao.applyChangedEvents(
            upserted = listOf(event(id = 1, begin = 30, end = 40, contentHash = 2)),
            removed = emptyList(),
            syncState = state(rangeStart = 0),
        )

        assertThat(dao.observeEventsOverlapping(0, Long.MAX_VALUE, calendarId = CALENDAR_ID).first().single().beginMillis).isEqualTo(30L)
    }

    @Test
    fun applyChangedEvents_withOnlyTheStateDoesNotReEmitTheEvents() = runTest {
        dao.replaceAllEvents(listOf(event(id = 1)), state(rangeStart = 0))

        dao.observeEventsOverlapping(0, Long.MAX_VALUE, calendarId = CALENDAR_ID).test {
            awaitItem()

            val next = state(rangeStart = 0).copy(fullHash = 99)
            dao.applyChangedEvents(upserted = emptyList(), removed = emptyList(), syncState = next)

            assertThat(dao.getSyncState()).isEqualTo(next)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun applyChangedEvents_rollsBackTheRowsWhenWritingTheStateFails() = runTest {
        val before = state(rangeStart = 0)
        dao.replaceAllEvents(listOf(event(id = 1)), before)
        rejectSyncStateUpdates()

        val result = runCatching {
            dao.applyChangedEvents(
                upserted = listOf(event(id = 2)),
                removed = listOf(EventKey(1, EventEntity.ORIGINAL_START_OF_NON_RECURRING_EVENT)),
                syncState = state(rangeStart = 0).copy(fullHash = 99),
            )
        }

        assertThat(result.isFailure).isTrue()
        assertThat(allEventIds()).containsExactly(1L)
        assertThat(dao.getSyncState()).isEqualTo(before)
    }

    @Test
    fun clearEventsAndSyncState_emptiesBothTables() = runTest {
        dao.replaceAllEvents(listOf(event(id = 1)), state(rangeStart = 0))

        dao.clearEventsAndSyncState()

        assertThat(allEventIds()).isEmpty()
        assertThat(dao.getSyncState()).isNull()
    }

    @Test
    fun getKeysAndContentHashes_readsEveryRowsKeyAndHash() = runTest {
        val series = listOf(
            event(id = 1, begin = 10, end = 20, originalStart = 10, rrule = "FREQ=DAILY", contentHash = 5),
            event(id = 1, begin = 30, end = 40, originalStart = 30, rrule = "FREQ=DAILY", contentHash = 6),
        )
        dao.replaceAllEvents(series + event(id = 2, contentHash = 7), state(rangeStart = 0))

        assertThat(dao.getKeysAndContentHashes()).containsExactly(
            EventKeyAndContentHash(EventKey(1, 10), 5),
            EventKeyAndContentHash(EventKey(1, 30), 6),
            EventKeyAndContentHash(EventKey(2, EventEntity.ORIGINAL_START_OF_NON_RECURRING_EVENT), 7),
        )
    }

    @Test
    fun observeEventsOverlapping_readsOccurrencesCrossingTheRangeButNotThoseTouchingItsEdges() = runTest {
        dao.replaceAllEvents(
            listOf(
                event(id = 1, begin = 50, end = 100),
                event(id = 2, begin = 90, end = 110),
                event(id = 3, begin = 120, end = 130),
                event(id = 4, begin = 190, end = 210),
                event(id = 5, begin = 200, end = 250),
            ),
            state(rangeStart = 0),
        )

        val ids = dao.observeEventsOverlapping(startMillis = 100, endMillis = 200, calendarId = CALENDAR_ID).first().map { it.eventId }

        assertThat(ids).containsExactly(2L, 3L, 4L).inOrder()
    }

    @Test
    fun observeEventsOverlapping_keepsEachOccurrenceOfOneEvent() = runTest {
        dao.replaceAllEvents(
            listOf(
                event(id = 1, begin = 10, end = 20, originalStart = 10, rrule = "FREQ=DAILY"),
                event(id = 1, begin = 30, end = 40, originalStart = 30, rrule = "FREQ=DAILY"),
            ),
            state(rangeStart = 0),
        )

        assertThat(dao.observeEventsOverlapping(0, 100, calendarId = CALENDAR_ID).first().map { it.beginMillis })
            .containsExactly(10L, 30L).inOrder()
    }

    @Test
    fun observeSyncSnapshot_isNullUntilTheFirstReplace_thenReadsStateWithItsOccurrencesInKeyOrder() = runTest {
        dao.observeSyncSnapshot().test {
            assertThat(awaitItem()).isNull()

            val state = state(rangeStart = 100)
            val later = event(id = 1, begin = 50, end = 60)
            val earlier = event(id = 2, begin = 10, end = 20)
            dao.replaceAllEvents(listOf(earlier, later), state)

            assertThat(awaitItem()).isEqualTo(EventSyncSnapshot(state, listOf(later, earlier)))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun replaceAllEvents_withNoOccurrencesStillRecordsTheRangeAsSynced() = runTest {
        val state = state(rangeStart = 100)

        dao.replaceAllEvents(emptyList(), state)

        assertThat(dao.observeSyncSnapshot().first()).isEqualTo(EventSyncSnapshot(state, emptyList()))
    }

    @Test
    fun observeEventsOverlapping_doesNotReadOccurrencesOfAnotherCalendar() = runTest {
        dao.replaceAllEvents(
            listOf(
                event(id = 1),
                event(id = 2, calendarId = CALENDAR_ID + 1),
            ),
            state(rangeStart = 0),
        )

        assertThat(dao.observeEventsOverlapping(0, Long.MAX_VALUE, calendarId = CALENDAR_ID).first().map { it.eventId })
            .containsExactly(1L)
        assertThat(dao.observeEventsOverlapping(0, Long.MAX_VALUE, calendarId = CALENDAR_ID + 1).first().map { it.eventId })
            .containsExactly(2L)
    }

    @Test
    fun unlinkCalendar_fromNow_retainsOnlyStartedOccurrencesWithTheCalendarColor() = runTest {
        dao.upsertCalendarLink(link())
        dao.replaceAllEvents(listOf(event(id = 1, begin = 10, end = 20), event(id = 2, begin = 50, end = 60)), state(rangeStart = 0))

        dao.unlinkCalendar(keepStartedBeforeMillis = 50)

        assertThat(dao.getLinkedCalendar()).isNull()
        assertThat(dao.getSyncState()).isNull()
        assertThat(allEvents()).containsExactly(event(id = 1).copy(isRetained = true, retainedColor = 0xFF0000))
    }

    @Test
    fun unlinkCalendar_all_deletesLinkedOccurrencesButKeepsOnesRetainedBefore() = runTest {
        dao.replaceAllEvents(listOf(event(id = 1, begin = 10, end = 20)), state(rangeStart = 0))
        dao.unlinkCalendar(keepStartedBeforeMillis = 50)
        dao.upsertCalendarLink(link())
        dao.applyChangedEvents(listOf(event(id = 2)), emptyList(), state(rangeStart = 0))

        dao.unlinkCalendar(keepStartedBeforeMillis = null)

        assertThat(allEvents().map { it.eventId to it.isRetained }).containsExactly(1L to true)
    }

    @Test
    fun retainedOccurrences_areLeftOutOfMatchingAndTheSnapshot_andAReadKeyReplacesThem() = runTest {
        dao.replaceAllEvents(listOf(event(id = 1), event(id = 2)), state(rangeStart = 0))
        dao.unlinkCalendar(keepStartedBeforeMillis = Long.MAX_VALUE)
        dao.upsertCalendarLink(link())
        val state = state(rangeStart = 0)
        dao.applyChangedEvents(listOf(event(id = 3)), emptyList(), state)

        assertThat(dao.getKeysAndContentHashes().map { it.key.eventId }).containsExactly(3L)
        assertThat(dao.observeSyncSnapshot().first()).isEqualTo(EventSyncSnapshot(state, listOf(event(id = 3))))

        dao.applyChangedEvents(listOf(event(id = 1)), emptyList(), state)
        dao.clearEventsAndSyncState()

        assertThat(allEvents().map { it.eventId to it.isRetained }).containsExactly(2L to true)
    }

    @Test
    fun syncState_comparesTheRangeItWasHashedOver() {
        val state = state(rangeStart = 100)

        assertThat(state.hasSameRange(100, 1_100)).isTrue()
        assertThat(state.hasSameRange(100, 1_200)).isFalse()
    }

    @Test
    fun isRecurring_coversSeriesAndMovedExceptions_butNotSingleEvents() {
        assertThat(event(id = 1).isRecurring).isFalse()
        assertThat(event(id = 1).copy(rrule = "").isRecurring).isFalse()
        assertThat(event(id = 1).copy(rrule = "FREQ=DAILY").isRecurring).isTrue()
        assertThat(event(id = 1).copy(originalEventId = 5, originalStartMillis = 600).isRecurring).isTrue()
    }

    @Test
    fun retainedOccurrences_areReadApartFromTheLinkedCalendarsOccurrences() = runTest {
        dao.replaceAllEvents(listOf(event(id = 1, begin = 10, end = 20)), state(rangeStart = 0))
        dao.unlinkCalendar(keepStartedBeforeMillis = 50)
        dao.upsertCalendarLink(link())
        dao.applyChangedEvents(listOf(event(id = 2, begin = 10, end = 20)), emptyList(), state(rangeStart = 0))

        assertThat(dao.observeEventsOverlapping(0, 100, calendarId = CALENDAR_ID).first().map { it.eventId }).containsExactly(2L)
        assertThat(dao.observeRetainedEventsOverlapping(0, 100).first().map { it.eventId }).containsExactly(1L)
        assertThat(dao.observeRetainedEventsOverlapping(20, 100).first()).isEmpty()
    }

    private suspend fun allEvents() = dao.observeEventsOverlapping(0, Long.MAX_VALUE, calendarId = CALENDAR_ID).first() +
        dao.observeRetainedEventsOverlapping(0, Long.MAX_VALUE).first()

    private fun link() = CalendarLinkEntity(
        accountName = "me",
        accountType = "LOCAL",
        calendarId = CALENDAR_ID,
        calendarSyncId = null,
        isWritable = true,
    )

    private suspend fun allEventIds() = dao.observeEventsOverlapping(0, Long.MAX_VALUE, calendarId = CALENDAR_ID).first().map { it.eventId }

    private fun rejectSyncStateUpdates() {
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_state BEFORE UPDATE ON event_sync_state " +
                "BEGIN SELECT RAISE(ABORT, 'denied'); END",
        )
    }

    private fun state(rangeStart: Long) = EventSyncStateEntity(
        rangeStartMillis = rangeStart,
        rangeEndMillis = rangeStart + 1_000,
        rangeTimeZone = "Asia/Seoul",
        calendarColor = 0xFF0000,
        fullHash = 1,
    )

    private fun event(
        id: Long,
        calendarId: Long = CALENDAR_ID,
        begin: Long = 10,
        end: Long = 20,
        originalStart: Long = EventEntity.ORIGINAL_START_OF_NON_RECURRING_EVENT,
        rrule: String? = null,
        contentHash: Long = 1,
    ) = EventEntity(
        eventId = id,
        calendarId = calendarId,
        originalStartMillis = originalStart,
        beginMillis = begin,
        endMillis = end,
        isAllDay = false,
        timeZone = "Asia/Seoul",
        originalEventId = null,
        iCalUid = "uid-$id",
        syncId = "sync-$id",
        originalSyncId = null,
        title = "title",
        location = null,
        description = null,
        rrule = rrule,
        contentHash = contentHash,
    )

    private companion object {
        const val CALENDAR_ID = 7L
    }
}
