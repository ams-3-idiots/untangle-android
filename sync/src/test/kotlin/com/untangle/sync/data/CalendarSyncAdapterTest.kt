package com.untangle.sync.data

import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.calendar.CalendarProviderReader
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.calendar.model.ProviderCalendar
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventKey
import com.untangle.core.database.model.EventKeyAndContentHash
import com.untangle.core.database.model.EventSyncStateEntity
import com.untangle.sync.data.mapper.toEntity
import com.untangle.sync.util.eventListToHash
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class CalendarSyncAdapterTest {

    private val calendar = mockk<CalendarProviderReader>()
    private val eventDao = mockk<EventDao>(relaxed = true) {
        coEvery { applyChangedEventsIfLinked(any(), any(), any(), any(), any(), any()) } returns true
    }
    private val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
    private val tokenManager = mockk<TokenManager> { every { authState } returns this@CalendarSyncAdapterTest.authState }
    private val syncAdapter = CalendarSyncAdapter(calendar, eventDao, tokenManager)

    @Test
    fun range_isThirtyDaysBeforeTodayMidnightToOneEightyDaysAfter() {
        val range = syncRange(TODAY, ZONE)

        assertThat(range.startMillis).isEqualTo(ZonedDateTime.of(2026, 10, 10, 0, 0, 0, 0, ZONE).toInstant().toEpochMilli())
        assertThat(range.endMillisExclusive).isEqualTo(ZonedDateTime.of(2027, 5, 8, 0, 0, 0, 0, ZONE).toInstant().toEpochMilli())
    }

    @Test
    fun firstSync_insertsReadInstancesAndWritesStateWithCalendarAndRange() = runTest {
        link(GOOGLE)
        stored()
        calendarReturns(instance(1), instance(2))

        assertThat(sync()).isEqualTo(CalendarSyncResult.SYNCED)

        val state = slot<EventSyncStateEntity>()
        coVerify { eventDao.applyChangedEventsIfLinked(GOOGLE, null, match { it.map(EventEntity::eventId) == listOf(1L, 2L) }, emptyList(), capture(state), GOOGLE) }
        val range = syncRange(TODAY, ZONE)
        assertThat(state.captured.rangeStartMillis).isEqualTo(range.startMillis)
        assertThat(state.captured.rangeEndMillis).isEqualTo(range.endMillisExclusive)
        assertThat(state.captured.rangeTimeZone).isEqualTo(ZONE.id)
    }

    @Test
    fun oneChangedEvent_writesOnlyThatRowAndRemovesRowsNoLongerRead() = runTest {
        link(GOOGLE)
        val unchanged = instance(1)
        stored(
            state(fullHash = 0),
            unchanged.toEntity(7),
            instance(2, title = "old").toEntity(7),
            instance(3).toEntity(7),
        )
        calendarReturns(unchanged, instance(2, title = "new"))

        sync()

        coVerify {
            eventDao.applyChangedEventsIfLinked(
                any(),
                any(),
                match { rows -> rows.map(EventEntity::eventId) == listOf(2L) && rows.single().title == "new" },
                listOf(EventKey(3, 0)),
                any(),
                any(),
            )
        }
    }

    @Test
    fun contentHash_separatorInsideValue_doesNotMoveFieldBoundary() {
        val a = instance(1, title = "a\u001Fb").copy(location = "c").toEntity(7)
        val b = instance(1, title = "a").copy(location = "b\u001Fc").toEntity(7)

        assertThat(a.contentHash).isNotEqualTo(b.contentHash)
    }

    @Test
    fun sameRangeAndFullHash_skipsRowComparisonAndWrites() = runTest {
        link(GOOGLE)
        val rows = listOf(instance(1).toEntity(7), instance(2).toEntity(7))
        stored(state(fullHash = eventListToHash(rows)), *rows.toTypedArray())
        calendarReturns(instance(1), instance(2))

        assertThat(sync()).isEqualTo(CalendarSyncResult.SYNCED)

        coVerify(exactly = 0) { eventDao.getKeysAndContentHashes() }
        coVerify(exactly = 0) { eventDao.applyChangedEventsIfLinked(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun sameEventsButCalendarColorChanged_writesOnlyTheState() = runTest {
        link(GOOGLE)
        val rows = listOf(instance(1).toEntity(7))
        stored(state(fullHash = eventListToHash(rows)).copy(calendarColor = 0x00FF00), *rows.toTypedArray())
        calendarReturns(instance(1))

        assertThat(sync()).isEqualTo(CalendarSyncResult.SYNCED)

        coVerify(exactly = 0) { eventDao.getKeysAndContentHashes() }
        coVerify { eventDao.applyChangedEventsIfLinked(GOOGLE, any(), emptyList(), emptyList(), state(fullHash = eventListToHash(rows)), GOOGLE) }
    }

    @Test
    fun contentHash_isStableAndChangesWithAnyStoredField() {
        val row = instance(1).toEntity(7)

        assertThat(instance(1).toEntity(7).contentHash).isEqualTo(row.contentHash)
        assertThat(instance(1, title = "other").toEntity(7).contentHash).isNotEqualTo(row.contentHash)
        assertThat(instance(1).copy(description = "memo").toEntity(7).contentHash).isNotEqualTo(row.contentHash)
        assertThat(instance(1).copy(endMillis = 99).toEntity(7).contentHash).isNotEqualTo(row.contentHash)
        assertThat(instance(1).toEntity(8).contentHash).isNotEqualTo(row.contentHash)
        assertThat(instance(1, iCalUid = "other").toEntity(7).contentHash).isNotEqualTo(row.contentHash)
        assertThat(instance(1).copy(originalSyncId = "series").toEntity(7).contentHash).isNotEqualTo(row.contentHash)
    }

    @Test
    fun permissionDenied_keepsTableAndState() = runTest {
        link(GOOGLE)
        stored(state(), instance(1).toEntity(7))
        coEvery { calendar.lookupCalendar(any()) } throws SecurityException()

        assertThat(sync()).isEqualTo(CalendarSyncResult.SKIPPED)

        assertNoWrites()
    }

    @Test
    fun calendarMissing_keepsTableAndState() = runTest {
        link(GOOGLE)
        stored(state(), instance(1).toEntity(7))
        coEvery { calendar.lookupCalendar(any()) } returns null

        assertThat(sync()).isEqualTo(CalendarSyncResult.SKIPPED)

        assertNoWrites()
    }

    @Test
    fun readFailure_keepsTableAndPropagates() = runTest {
        link(GOOGLE)
        stored(state(), instance(1).toEntity(7))
        coEvery { calendar.lookupCalendar(any()) } returns device(GOOGLE)
        coEvery { calendar.loadResolvedInstances(any(), any()) } throws IllegalStateException("provider")

        assertThat(runCatching { sync() }.isFailure).isTrue()

        assertNoWrites()
    }

    @Test
    fun unlinkedDevice_doesNotReadCalendarOrWrite() = runTest {
        link(null)
        stored()

        assertThat(sync()).isEqualTo(CalendarSyncResult.SKIPPED)

        coVerify(exactly = 0) { calendar.lookupCalendar(any()) }
        coVerify(exactly = 0) { calendar.loadResolvedInstances(any(), any()) }
        assertNoWrites()
    }

    @Test
    fun linkTurnedOff_clearsTableAndState() = runTest {
        link(null)
        stored(state(), instance(1).toEntity(7))

        assertThat(sync()).isEqualTo(CalendarSyncResult.SKIPPED)

        coVerify { eventDao.clearEventsAndSyncStateIfUnlinked() }
        coVerify(exactly = 0) { calendar.lookupCalendar(any()) }
    }

    @Test
    fun linkedCalendarChanged_removesOldCalendarRowsAndKeepsOnlyNewOnesWithoutClearing() = runTest {
        val other = GOOGLE.copy(calendarId = 8, calendarSyncId = "other")
        link(other)
        stored(state(), instance(1).toEntity(7), instance(2).toEntity(7))
        calendarReturns(instance(5), instance(6), linked = other)

        sync()

        coVerify(exactly = 0) { eventDao.clearEventsAndSyncStateIfUnlinked() }
        coVerify {
            eventDao.applyChangedEventsIfLinked(
                any(),
                any(),
                match { rows -> rows.map(EventEntity::eventId) == listOf(5L, 6L) && rows.all { it.calendarId == 8L } },
                match { removed -> removed.toSet() == setOf(EventKey(1, 0), EventKey(2, 0)) },
                any(),
                any(),
            )
        }
    }

    @Test
    fun newDeviceCalendarId_isUsedForTheLinkAndItsOccurrences() = runTest {
        link(GOOGLE)
        stored(state(), instance(1).toEntity(GOOGLE.calendarId))
        calendarReturns(instance(1), calendarId = 99L)

        assertThat(sync()).isEqualTo(CalendarSyncResult.SYNCED)
        coVerify {
            eventDao.applyChangedEventsIfLinked(
                GOOGLE,
                any(),
                match { it.single().calendarId == 99L },
                emptyList(),
                any(),
                GOOGLE.copy(calendarId = 99L, isWritable = false),
            )
        }
    }

    @Test
    fun linkedCalendarChanged_keepsTableWhenNewCalendarCannotBeRead() = runTest {
        link(GOOGLE.copy(calendarId = 8, calendarSyncId = "other"))
        stored(state(), instance(1).toEntity(7))
        coEvery { calendar.lookupCalendar(any()) } throws SecurityException()

        sync()

        assertNoWrites()
    }

    @Test
    fun localCalendarWithoutICalUid_isIdentifiedByDeviceCalendarIdAndStored() = runTest {
        val local = local(calendarId = 3)
        link(local)
        stored(state(), instance(1).toEntity(3))
        calendarReturns(instance(1), instance(2, iCalUid = null), linked = local)

        sync()

        coVerify(exactly = 0) { eventDao.clearEventsAndSyncStateIfUnlinked() }
        coVerify {
            eventDao.applyChangedEventsIfLinked(
                any(),
                any(),
                match { rows -> rows.map(EventEntity::eventId) == listOf(2L) && rows.single().calendarId == 3L },
                emptyList(),
                any(),
                any(),
            )
        }
    }

    @Test
    fun signedOut_doesNotReadCalendar() = runTest {
        link(GOOGLE)
        stored()
        authState.value = AuthState.Unauthenticated

        assertThat(sync()).isEqualTo(CalendarSyncResult.SKIPPED)

        coVerify(exactly = 0) { calendar.lookupCalendar(any()) }
    }

    private suspend fun sync() = syncAdapter.sync(TODAY, ZONE)

    private fun assertNoWrites() {
        coVerify(exactly = 0) { eventDao.applyChangedEventsIfLinked(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { eventDao.clearEventsAndSyncStateIfUnlinked() }
    }

    private fun link(linked: CalendarLinkEntity?) {
        coEvery { eventDao.getLinkedCalendar() } returns linked
    }

    private fun stored(state: EventSyncStateEntity? = null, vararg rows: EventEntity) {
        coEvery { eventDao.getSyncState() } returns state
        coEvery { eventDao.getKeysAndContentHashes() } returns rows.map { EventKeyAndContentHash(it.key, it.contentHash) }
    }

    private fun calendarReturns(vararg instances: ProviderInstance, linked: CalendarLinkEntity = GOOGLE, calendarId: Long = linked.calendarId) {
        coEvery { calendar.lookupCalendar(linked.info()) } returns device(linked, calendarId)
        coEvery { calendar.loadResolvedInstances(device(linked, calendarId), any()) } returns instances.toList()
    }

    private fun device(linked: CalendarLinkEntity, calendarId: Long = linked.calendarId) = ProviderCalendar(
        info = linked.info().copy(deviceCalendarId = calendarId),
        displayName = "calendar",
        color = 0xFF0000,
        isWritable = false,
        isLocal = linked.calendarSyncId == null,
        isPrimary = false,
    )

    private fun CalendarLinkEntity.info() = CalendarInfo(accountName, accountType, calendarSyncId, calendarId)

    private fun state(fullHash: Long = 0): EventSyncStateEntity {
        val range = syncRange(TODAY, ZONE)
        return EventSyncStateEntity(
            rangeStartMillis = range.startMillis,
            rangeEndMillis = range.endMillisExclusive,
            rangeTimeZone = ZONE.id,
            calendarColor = 0xFF0000,
            fullHash = fullHash,
        )
    }

    private fun instance(id: Long, title: String = "title", iCalUid: String? = "uid-$id") = ProviderInstance(
        eventId = id,
        beginMillis = 1_000L * id,
        endMillis = 1_000L * id + 500,
        isAllDay = false,
        timeZone = "Asia/Seoul",
        originalStartMillis = ProviderInstance.ORIGINAL_START_OF_NON_RECURRING_EVENT,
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
        fun local(calendarId: Long) =
            CalendarLinkEntity(accountName = "Phone", accountType = "LOCAL", calendarId = calendarId, calendarSyncId = null, isWritable = true)

        val GOOGLE = CalendarLinkEntity(accountName = "me@example.com", accountType = "com.google", calendarId = 7, calendarSyncId = "primary", isWritable = true)
    }
}
