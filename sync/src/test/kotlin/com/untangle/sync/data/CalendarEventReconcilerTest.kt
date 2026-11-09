package com.untangle.sync.data

import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.calendar.DeviceCalendarDataSource
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.CalendarInstance
import com.untangle.core.calendar.model.DeviceCalendarType
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventKey
import com.untangle.core.database.model.EventKeyAndContentHash
import com.untangle.core.database.model.EventSyncStateEntity
import com.untangle.core.datastore.calendar.CalendarLinkPreferencesDataSource
import com.untangle.core.datastore.calendar.LinkedCalendar
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarEventReconcilerTest {

    private val linkStore = mockk<CalendarLinkPreferencesDataSource>()
    private val calendar = mockk<DeviceCalendarDataSource>()
    private val eventDao = mockk<EventDao>(relaxed = true)
    private val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
    private val tokenManager = mockk<TokenManager> { every { authState } returns this@CalendarEventReconcilerTest.authState }
    private val transactionRunner = object : TransactionRunner {
        override suspend fun <T> run(block: suspend () -> T): T = block()
    }
    private val reconciler = CalendarEventReconciler(linkStore, calendar, eventDao, tokenManager, transactionRunner)

    @Test
    fun range_isThirtyDaysBeforeTodayMidnightToOneEightyDaysAfter() {
        val range = syncRange(TODAY, ZONE)

        assertThat(range.startMillis).isEqualTo(ZonedDateTime.of(2026, 10, 10, 0, 0, 0, 0, ZONE).toInstant().toEpochMilli())
        assertThat(range.endMillisExclusive).isEqualTo(ZonedDateTime.of(2027, 5, 8, 0, 0, 0, 0, ZONE).toInstant().toEpochMilli())
    }

    @Test
    fun firstReconcile_insertsReadInstancesAndWritesStateWithCalendarAndRange() = runTest {
        link(GOOGLE)
        stored()
        calendarReturns(instance(1), instance(2))

        assertThat(reconcile()).isEqualTo(CalendarReconcileResult.SYNCED)

        val state = slot<EventSyncStateEntity>()
        coVerify { eventDao.applyChangedEvents(match { it.map(EventEntity::eventId) == listOf(1L, 2L) }, emptyList(), capture(state)) }
        val range = syncRange(TODAY, ZONE)
        assertThat(state.captured.accountName).isEqualTo(GOOGLE.accountName)
        assertThat(state.captured.accountType).isEqualTo(GOOGLE.accountType)
        assertThat(state.captured.calendarSyncId).isEqualTo(GOOGLE.calendarSyncId)
        assertThat(state.captured.rangeStartMillis).isEqualTo(range.startMillis)
        assertThat(state.captured.rangeEndMillis).isEqualTo(range.endMillisExclusive)
        assertThat(state.captured.rangeTimeZone).isEqualTo(ZONE.id)
    }

    @Test
    fun oneChangedEvent_writesOnlyThatRowAndRemovesRowsNoLongerRead() = runTest {
        link(GOOGLE)
        val unchanged = instance(1)
        stored(
            state(GOOGLE, fullHash = 0),
            unchanged.toEntity(),
            instance(2, title = "old").toEntity(),
            instance(3).toEntity(),
        )
        calendarReturns(unchanged, instance(2, title = "new"))

        reconcile()

        coVerify {
            eventDao.applyChangedEvents(
                match { rows -> rows.map(EventEntity::eventId) == listOf(2L) && rows.single().title == "new" },
                listOf(EventKey(3, 0)),
                any(),
            )
        }
    }

    @Test
    fun sameRangeAndFullHash_skipsRowComparisonAndWrites() = runTest {
        link(GOOGLE)
        val rows = listOf(instance(1).toEntity(), instance(2).toEntity())
        stored(state(GOOGLE, fullHash = fullHash(rows)), *rows.toTypedArray())
        calendarReturns(instance(1), instance(2))

        assertThat(reconcile()).isEqualTo(CalendarReconcileResult.SYNCED)

        coVerify(exactly = 0) { eventDao.getKeysAndContentHashes() }
        coVerify(exactly = 0) { eventDao.applyChangedEvents(any(), any(), any()) }
    }

    @Test
    fun rowHash_isStableAndChangesWithAnyStoredField() {
        val row = instance(1).toEntity()

        assertThat(instance(1).toEntity().contentHash).isEqualTo(row.contentHash)
        assertThat(instance(1, title = "other").toEntity().contentHash).isNotEqualTo(row.contentHash)
        assertThat(instance(1).copy(description = "memo").toEntity().contentHash).isNotEqualTo(row.contentHash)
        assertThat(instance(1).copy(endMillis = 99).toEntity().contentHash).isNotEqualTo(row.contentHash)
    }

    @Test
    fun permissionDenied_keepsTableAndState() = runTest {
        link(GOOGLE)
        stored(state(GOOGLE), instance(1).toEntity())
        coEvery { calendar.findCalendar(any()) } throws SecurityException()

        assertThat(reconcile()).isEqualTo(CalendarReconcileResult.SKIPPED)

        assertNoWrites()
    }

    @Test
    fun calendarMissing_keepsTableAndState() = runTest {
        link(GOOGLE)
        stored(state(GOOGLE), instance(1).toEntity())
        coEvery { calendar.findCalendar(any()) } returns null

        assertThat(reconcile()).isEqualTo(CalendarReconcileResult.SKIPPED)

        assertNoWrites()
    }

    @Test
    fun readFailure_keepsTableAndPropagates() = runTest {
        link(GOOGLE)
        stored(state(GOOGLE), instance(1).toEntity())
        coEvery { calendar.findCalendar(any()) } returns device(GOOGLE)
        coEvery { calendar.readInstances(any(), any(), any()) } throws IllegalStateException("provider")

        assertThat(runCatching { reconcile() }.isFailure).isTrue()

        assertNoWrites()
    }

    @Test
    fun unlinkedDevice_doesNotReadCalendarOrWrite() = runTest {
        link(null)
        stored()

        assertThat(reconcile()).isEqualTo(CalendarReconcileResult.SKIPPED)

        coVerify(exactly = 0) { calendar.findCalendar(any()) }
        coVerify(exactly = 0) { calendar.readInstances(any(), any(), any()) }
        assertNoWrites()
    }

    @Test
    fun linkTurnedOff_clearsTableAndState() = runTest {
        link(null)
        stored(state(GOOGLE), instance(1).toEntity())

        assertThat(reconcile()).isEqualTo(CalendarReconcileResult.SKIPPED)

        coVerify { eventDao.clearEventsAndSyncState() }
        coVerify(exactly = 0) { calendar.findCalendar(any()) }
    }

    @Test
    fun linkedCalendarChanged_clearsThenFillsFromNewCalendar() = runTest {
        val other = GOOGLE.copy(calendarSyncId = "other")
        link(other)
        stored(state(GOOGLE), instance(1).toEntity())
        calendarReturns(instance(5), linked = other)

        reconcile()

        coVerify { eventDao.clearEventsAndSyncState() }
        coVerify { eventDao.applyChangedEvents(match { it.map(EventEntity::eventId) == listOf(5L) }, any(), any()) }
    }

    @Test
    fun linkedCalendarChanged_clearsEvenWhenNewCalendarCannotBeRead() = runTest {
        link(GOOGLE.copy(calendarSyncId = "other"))
        stored(state(GOOGLE), instance(1).toEntity())
        coEvery { calendar.findCalendar(any()) } throws SecurityException()

        reconcile()

        coVerify { eventDao.clearEventsAndSyncState() }
    }

    @Test
    fun localCalendarWithoutICalUid_isIdentifiedByDeviceCalendarIdAndStored() = runTest {
        val local = LinkedCalendar("Phone", "LOCAL", calendarSyncId = null, deviceCalendarId = 3)
        link(local)
        stored(state(local, calendarId = 3), instance(1).toEntity())
        calendarReturns(instance(1), instance(2, iCalUid = null), linked = local)

        reconcile()

        coVerify(exactly = 0) { eventDao.clearEventsAndSyncState() }
        coVerify {
            eventDao.applyChangedEvents(
                match { it.map(EventEntity::eventId) == listOf(2L) },
                emptyList(),
                match { it.calendarId == 3L && it.calendarSyncId == null },
            )
        }
    }

    @Test
    fun localCalendarSwitchedToAnotherLocal_clearsTable() = runTest {
        link(LinkedCalendar("Phone", "LOCAL", calendarSyncId = null, deviceCalendarId = 4))
        stored(state(LinkedCalendar("Phone", "LOCAL", null, 3), calendarId = 3), instance(1).toEntity())
        coEvery { calendar.findCalendar(any()) } returns null

        reconcile()

        coVerify { eventDao.clearEventsAndSyncState() }
    }

    @Test
    fun sessionEndedWhileReading_doesNotWriteRows() = runTest {
        link(GOOGLE)
        stored()
        coEvery { calendar.findCalendar(GOOGLE.info()) } returns device(GOOGLE)
        coEvery { calendar.readInstances(GOOGLE.info(), any(), any()) } coAnswers {
            authState.value = AuthState.Unauthenticated
            listOf(instance(1))
        }

        assertThat(reconcile()).isEqualTo(CalendarReconcileResult.SKIPPED)

        assertNoWrites()
    }

    @Test
    fun signedOut_doesNotReadCalendar() = runTest {
        link(GOOGLE)
        stored()
        authState.value = AuthState.Unauthenticated

        assertThat(reconcile()).isEqualTo(CalendarReconcileResult.SKIPPED)

        coVerify(exactly = 0) { calendar.findCalendar(any()) }
    }

    private suspend fun reconcile() = reconciler.reconcile(TODAY, ZONE)

    private fun assertNoWrites() {
        coVerify(exactly = 0) { eventDao.applyChangedEvents(any(), any(), any()) }
        coVerify(exactly = 0) { eventDao.replaceAllEvents(any(), any()) }
        coVerify(exactly = 0) { eventDao.clearEventsAndSyncState() }
    }

    private fun link(linked: LinkedCalendar?) {
        every { linkStore.linkedCalendar } returns flowOf(linked)
    }

    private fun stored(state: EventSyncStateEntity? = null, vararg rows: EventEntity) {
        coEvery { eventDao.getSyncState() } returns state
        coEvery { eventDao.getKeysAndContentHashes() } returns rows.map { EventKeyAndContentHash(it.key, it.contentHash) }
    }

    private fun calendarReturns(vararg instances: CalendarInstance, linked: LinkedCalendar = GOOGLE, calendarId: Long = linked.deviceCalendarId) {
        coEvery { calendar.findCalendar(linked.info()) } returns device(linked, calendarId)
        coEvery { calendar.readInstances(linked.info(), any(), any()) } returns instances.toList()
    }

    private fun device(linked: LinkedCalendar, calendarId: Long = linked.deviceCalendarId) = DeviceCalendarType(
        info = linked.info().copy(deviceCalendarId = calendarId),
        displayName = "calendar",
        color = 0xFF0000,
        isWritable = false,
        isLocal = linked.calendarSyncId == null,
        isPrimary = false,
    )

    private fun LinkedCalendar.info() = CalendarInfo(accountName, accountType, calendarSyncId, deviceCalendarId)

    private fun state(linked: LinkedCalendar, calendarId: Long = 7, fullHash: Long = 0): EventSyncStateEntity {
        val range = syncRange(TODAY, ZONE)
        return EventSyncStateEntity(
            accountName = linked.accountName,
            accountType = linked.accountType,
            calendarId = calendarId,
            calendarSyncId = linked.calendarSyncId,
            rangeStartMillis = range.startMillis,
            rangeEndMillis = range.endMillisExclusive,
            rangeTimeZone = ZONE.id,
            calendarColor = 0xFF0000,
            fullHash = fullHash,
        )
    }

    private fun instance(id: Long, title: String = "title", iCalUid: String? = "uid-$id") = CalendarInstance(
        eventId = id,
        beginMillis = 1_000L * id,
        endMillis = 1_000L * id + 500,
        isAllDay = false,
        timeZone = "Asia/Seoul",
        originalStartMillis = CalendarInstance.ORIGINAL_START_OF_NON_RECURRING_EVENT,
        originalEventId = null,
        iCalUid = iCalUid,
        syncId = null,
        originalSyncId = null,
        title = title,
        location = null,
        description = null,
        rrule = null,
    )

    private companion object {
        val ZONE: ZoneId = ZoneId.of("Asia/Seoul")
        val TODAY: LocalDate = LocalDate.of(2026, 11, 9)
        val GOOGLE = LinkedCalendar("me@example.com", "com.google", calendarSyncId = "primary", deviceCalendarId = 7)
    }
}
