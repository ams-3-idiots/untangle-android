package com.untangle.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventIdentityKeyKind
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
    fun replaceRange_leavesOnlyTheNewOccurrencesAndState() = runTest {
        dao.replaceRange(state(rangeStart = 0), listOf(event(id = 1), event(id = 2)))

        val next = state(rangeStart = 100)
        dao.replaceRange(next, listOf(event(id = 3)))

        assertThat(dao.observeOverlapping(0, Long.MAX_VALUE).first().map { it.eventId }).containsExactly(3L)
        assertThat(dao.observeSyncState().first()).isEqualTo(next)
    }

    @Test
    fun replaceRange_rollsBackTheOccurrencesWhenWritingTheStateFails() = runTest {
        val before = state(rangeStart = 0)
        dao.replaceRange(before, listOf(event(id = 1)))
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_state BEFORE UPDATE ON event_sync_state " +
                "BEGIN SELECT RAISE(ABORT, 'denied'); END",
        )

        val result = runCatching { dao.replaceRange(state(rangeStart = 100), listOf(event(id = 2))) }

        assertThat(result.isFailure).isTrue()
        assertThat(dao.observeOverlapping(0, Long.MAX_VALUE).first().map { it.eventId }).containsExactly(1L)
        assertThat(dao.observeSyncState().first()).isEqualTo(before)
    }

    @Test
    fun replaceRange_neverEmitsTheEmptiedTable() = runTest {
        dao.replaceRange(state(rangeStart = 0), listOf(event(id = 1)))

        dao.observeOverlapping(0, Long.MAX_VALUE).test {
            assertThat(awaitItem().map { it.eventId }).containsExactly(1L)

            dao.replaceRange(state(rangeStart = 100), listOf(event(id = 2)))

            assertThat(awaitItem().map { it.eventId }).containsExactly(2L)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeOverlapping_readsOccurrencesCrossingTheRangeButNotThoseTouchingItsEdges() = runTest {
        dao.replaceRange(
            state(rangeStart = 0),
            listOf(
                event(id = 1, begin = 50, end = 100),
                event(id = 2, begin = 90, end = 110),
                event(id = 3, begin = 120, end = 130),
                event(id = 4, begin = 190, end = 210),
                event(id = 5, begin = 200, end = 250),
            ),
        )

        val ids = dao.observeOverlapping(startMillis = 100, endMillis = 200).first().map { it.eventId }

        assertThat(ids).containsExactly(2L, 3L, 4L).inOrder()
    }

    @Test
    fun observeOverlapping_keepsEachOccurrenceOfOneEvent() = runTest {
        dao.replaceRange(
            state(rangeStart = 0),
            listOf(event(id = 1, begin = 10, end = 20), event(id = 1, begin = 30, end = 40)),
        )

        assertThat(dao.observeOverlapping(0, 100).first().map { it.beginMillis })
            .containsExactly(10L, 30L).inOrder()
    }

    @Test
    fun observeSyncSnapshot_isNullUntilTheFirstReplace_thenReadsStateWithItsOccurrences() = runTest {
        dao.observeSyncSnapshot().test {
            assertThat(awaitItem()).isNull()

            val state = state(rangeStart = 100)
            val events = listOf(event(id = 1))
            dao.replaceRange(state, events)

            assertThat(awaitItem()).isEqualTo(EventSyncSnapshot(state, events))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun replaceRange_withNoOccurrencesStillRecordsTheRangeAsSynced() = runTest {
        val state = state(rangeStart = 100)

        dao.replaceRange(state, emptyList())

        assertThat(dao.observeSyncSnapshot().first()).isEqualTo(EventSyncSnapshot(state, emptyList()))
    }

    @Test
    fun syncState_tellsLocalCalendarsApartByCalendarId() = runTest {
        val local = state(rangeStart = 0).copy(accountType = "LOCAL", calendarSyncId = null, calendarId = 3)

        dao.replaceRange(local, emptyList())

        val stored = dao.observeSyncState().first()
        assertThat(stored?.calendarSyncId).isNull()
        assertThat(stored?.calendarId).isEqualTo(3L)
    }

    @Test
    fun rowsKeepTheIdentityKeyAndItsKind() = runTest {
        val fallback = event(id = 1).copy(identityKey = "fallback", identityKeyKind = EventIdentityKeyKind.FALLBACK)
        val iCal = event(id = 2, begin = 20, end = 30)

        dao.replaceRange(state(rangeStart = 0), listOf(fallback, iCal))

        assertThat(dao.observeOverlapping(0, Long.MAX_VALUE).first()).containsExactly(fallback, iCal).inOrder()
    }

    @Test
    fun isRecurring_coversSeriesAndMovedExceptions_butNotSingleEvents() {
        assertThat(event(id = 1).isRecurring).isFalse()
        assertThat(event(id = 1).copy(rrule = "").isRecurring).isFalse()
        assertThat(event(id = 1).copy(rrule = "FREQ=DAILY").isRecurring).isTrue()
        assertThat(event(id = 1).copy(originalStartMillis = 5).isRecurring).isTrue()
    }

    private fun state(rangeStart: Long) = EventSyncStateEntity(
        accountName = "me@example.com",
        accountType = "com.google",
        calendarId = 7,
        calendarSyncId = "calendar",
        rangeStartMillis = rangeStart,
        rangeEndMillis = rangeStart + 1_000,
        rangeTimeZone = "Asia/Seoul",
        calendarColor = 0xFF0000,
    )

    private fun event(id: Long, begin: Long = 10, end: Long = 20) = EventEntity(
        eventId = id,
        beginMillis = begin,
        endMillis = end,
        isAllDay = false,
        timeZone = "Asia/Seoul",
        identityKey = "uid-$id",
        identityKeyKind = EventIdentityKeyKind.ICAL_UID,
        originalStartMillis = null,
        originalEventId = null,
        syncId = "sync-$id",
        title = "title",
        location = null,
        description = null,
        rrule = null,
    )
}
