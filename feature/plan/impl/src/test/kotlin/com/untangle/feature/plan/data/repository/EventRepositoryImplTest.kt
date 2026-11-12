package com.untangle.feature.plan.data.repository

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.calendar.CalendarEventNotFoundException
import com.untangle.core.calendar.CalendarNotFoundException
import com.untangle.core.calendar.CalendarProviderWriter
import com.untangle.core.calendar.CalendarSyncDisabledException
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ChangedEvent
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventSyncStateEntity
import com.untangle.feature.plan.domain.model.PlanCalendarEventRef
import com.untangle.feature.plan.domain.model.PlanCalendarWriteException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

// 서울(UTC+9)로 고정해 종일 일정의 UTC 날짜와 기기 하루가 어긋나는 경우를 만든다.
private val SEOUL = ZoneId.of("Asia/Seoul")
private val DAY = LocalDate.of(2026, 10, 5)
private const val CALENDAR_ID = 3L
private const val COLOR = 0xFF3366
private const val RETAINED_COLOR = 0x33AA66

class EventRepositoryImplTest {

    private val eventDao: EventDao = mockk()
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val writer: CalendarProviderWriter = mockk()
    private val repository = EventRepositoryImpl(eventDao, writer, crashReporter)
    private lateinit var savedZone: TimeZone

    @Before
    fun setUp() {
        savedZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(SEOUL))
        every { eventDao.observeCalendarLink() } returns flowOf(link())
        every { eventDao.observeSyncState() } returns flowOf(syncState(DAY.minusDays(30), DAY.plusDays(180)))
        every { eventDao.observeRetainedEventsOverlapping(any(), any()) } returns flowOf(emptyList())
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(savedZone)
    }

    @Test
    fun `연결 행이 없으면 사본을 읽지 않고 빈 목록을 낸다`() = runTest {
        every { eventDao.observeCalendarLink() } returns flowOf(null)

        assertThat(repository.observeEvents(DAY).first()).isEmpty()
        verify(exactly = 0) { eventDao.observeEventsOverlapping(any(), any(), any()) }
    }

    @Test
    fun `맞춘 적이 없거나 맞춘 기간 밖의 날은 빈 목록을 낸다`() = runTest {
        every { eventDao.observeSyncState() } returns flowOf(null)
        assertThat(repository.observeEvents(DAY).first()).isEmpty()

        every { eventDao.observeSyncState() } returns flowOf(syncState(DAY.plusDays(1), DAY.plusDays(10)))
        assertThat(repository.observeEvents(DAY).first()).isEmpty()
        verify(exactly = 0) { eventDao.observeEventsOverlapping(any(), any(), any()) }
    }

    @Test
    fun `연결한 캘린더를 앞뒤 하루씩 넓혀 읽고 그날에 걸친 일정만 낸다`() = runTest {
        val timed = row(1, at(DAY, 10), at(DAY, 11))
        val endsAtMidnight = row(2, at(DAY.minusDays(1), 23), at(DAY, 0))
        val allDayToday = row(3, utc(DAY), utc(DAY.plusDays(1)), isAllDay = true)
        // 서울 기준으로는 오늘 09시까지 걸치지만, 종일 일정은 UTC 날짜로 보아 어제 일정이다.
        val allDayYesterday = row(4, utc(DAY.minusDays(1)), utc(DAY), isAllDay = true)
        every { eventDao.observeEventsOverlapping(any(), any(), any()) } returns
            flowOf(listOf(endsAtMidnight, allDayYesterday, timed, allDayToday))

        val events = repository.observeEvents(DAY).first()

        // 종일 일정의 시작(UTC 0시)은 서울 9시라 10시 일정보다 앞이다.
        assertThat(events.map { it.eventId }).containsExactly(3L, 1L).inOrder()
        assertThat(events[1].start).isEqualTo(DAY.atTime(10, 0))
        assertThat(events[1].color).isEqualTo(COLOR)
        assertThat(events[0].start).isEqualTo(DAY.atStartOfDay())
        assertThat(events[0].end).isEqualTo(DAY.plusDays(1).atStartOfDay())
        val dayStart = at(DAY, 0)
        val dayEnd = at(DAY.plusDays(1), 0)
        val dayMillis = dayEnd - dayStart
        verify { eventDao.observeEventsOverlapping(dayStart - dayMillis, dayEnd + dayMillis, CALENDAR_ID) }
    }

    @Test
    fun `길이가 0인 일정은 시작한 날에만 낸다`() = runTest {
        val zero = row(1, at(DAY, 0), at(DAY, 0))
        every { eventDao.observeEventsOverlapping(any(), any(), any()) } returns flowOf(listOf(zero))

        assertThat(repository.observeEvents(DAY).first()).hasSize(1)
        assertThat(repository.observeEvents(DAY.minusDays(1)).first()).isEmpty()
    }

    @Test
    fun `읽기 전용으로 연결한 캘린더의 일정은 쓸 수 없는 일정으로 낸다`() = runTest {
        every { eventDao.observeCalendarLink() } returns flowOf(link().copy(isWritable = false))
        every { eventDao.observeEventsOverlapping(any(), any(), any()) } returns flowOf(listOf(row(1, at(DAY, 10), at(DAY, 11))))

        assertThat(repository.observeEvents(DAY).first().single().isWritable).isFalse()
    }

    @Test
    fun `시각 쓰기는 연결한 캘린더의 그 회차에 시작과 끝만 쓰고 고친 행의 키를 돌려준다`() = runTest {
        coEvery { eventDao.getLinkedCalendar() } returns link()
        coEvery { writer.updateEvent(any(), any()) } returns EventKey(9, 100, 1)

        val written = repository.setEventTime(PlanCalendarEventRef(1, 100, null), 200, 300)

        assertThat(written).isEqualTo(PlanCalendarEventRef(9, 100, 1))
        coVerify {
            writer.updateEvent(
                CalendarInfo("a", "com.google", null, CALENDAR_ID),
                ChangedEvent(EventKey(1, 100, null), startMillis = 200, endMillis = 300),
            )
        }
    }

    @Test
    fun `쓰기 실패는 이유를 가진 도메인 예외로 옮기고 권한 없음은 그대로 던진다`() = runTest {
        coEvery { eventDao.getLinkedCalendar() } returns null
        assertThat(writeFailure()).isEqualTo(PlanCalendarWriteException.Reason.CALENDAR_MISSING)

        coEvery { eventDao.getLinkedCalendar() } returns link()
        mapOf(
            CalendarNotFoundException() to PlanCalendarWriteException.Reason.CALENDAR_MISSING,
            CalendarEventNotFoundException() to PlanCalendarWriteException.Reason.EVENT_MISSING,
            CalendarSyncDisabledException() to PlanCalendarWriteException.Reason.SYNC_OFF,
        ).forEach { (thrown, reason) ->
            coEvery { writer.updateEvent(any(), any()) } throws thrown
            assertThat(writeFailure()).isEqualTo(reason)
        }

        val denied = SecurityException("permission")
        coEvery { writer.updateEvent(any(), any()) } throws denied
        assertThat(runCatching { repository.setEventTime(PlanCalendarEventRef(1, 100, null), 200, 300) }.exceptionOrNull())
            .isSameInstanceAs(denied)
    }

    private suspend fun writeFailure(): PlanCalendarWriteException.Reason? =
        (runCatching { repository.setEventTime(PlanCalendarEventRef(1, 100, null), 200, 300) }.exceptionOrNull() as? PlanCalendarWriteException)?.reason

    @Test
    fun `반복 회차와 회차 하나만 옮긴 예외 회차를 반복 일정으로 낸다`() = runTest {
        val single = row(1, at(DAY, 9), at(DAY, 10))
        val recurring = row(2, at(DAY, 10), at(DAY, 11)).copy(rrule = "FREQ=WEEKLY", originalStartMillis = at(DAY, 10))
        val exception = row(3, at(DAY, 11), at(DAY, 12)).copy(originalEventId = 2L, originalStartMillis = at(DAY, 11))
        every { eventDao.observeEventsOverlapping(any(), any(), any()) } returns flowOf(listOf(single, recurring, exception))

        assertThat(repository.observeEvents(DAY).first().map { it.isRecurring }).containsExactly(false, true, true).inOrder()
    }

    @Test
    fun `시간대가 바뀐 뒤 맞추기가 사본 상태를 다시 쓰면 새 시간대의 하루로 다시 읽는다`() = runTest {
        val state = MutableStateFlow(syncState(DAY.minusDays(30), DAY.plusDays(180)))
        every { eventDao.observeSyncState() } returns state
        every { eventDao.observeEventsOverlapping(any(), any(), any()) } returns flowOf(listOf(row(1, at(DAY, 10), at(DAY, 11))))

        repository.observeEvents(DAY).test {
            assertThat(awaitItem().single().start).isEqualTo(DAY.atTime(10, 0))

            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            state.value = state.value.copy(rangeStartMillis = state.value.rangeStartMillis - 1, rangeTimeZone = "UTC")

            assertThat(awaitItem().single().start).isEqualTo(DAY.atTime(1, 0))
        }
        val utcStart = utc(DAY)
        val dayMillis = utc(DAY.plusDays(1)) - utcStart
        verify { eventDao.observeEventsOverlapping(utcStart - dayMillis, utcStart + 2 * dayMillis, CALENDAR_ID) }
    }

    @Test
    fun `연동을 끈 뒤에도 남긴 회차는 자기 색으로 내고 남김 표시를 붙인다`() = runTest {
        every { eventDao.observeCalendarLink() } returns flowOf(null)
        every { eventDao.observeSyncState() } returns flowOf(null)
        val retained = row(1, at(DAY, 9), at(DAY, 10)).copy(isRetained = true, retainedColor = RETAINED_COLOR)
        every { eventDao.observeRetainedEventsOverlapping(any(), any()) } returns flowOf(listOf(retained))

        val event = repository.observeEvents(DAY).first().single()

        assertThat(event.isRetained).isTrue()
        assertThat(event.color).isEqualTo(RETAINED_COLOR)
        val dayMillis = at(DAY.plusDays(1), 0) - at(DAY, 0)
        verify { eventDao.observeRetainedEventsOverlapping(at(DAY, 0) - dayMillis, at(DAY.plusDays(1), 0) + dayMillis) }
    }

    @Test
    fun `연결한 캘린더의 회차와 남긴 회차를 시작 순으로 함께 내고 남긴 회차는 쓸 수 없는 일정으로 낸다`() = runTest {
        every { eventDao.observeEventsOverlapping(any(), any(), any()) } returns flowOf(listOf(row(2, at(DAY, 11), at(DAY, 12))))
        val retained = row(1, at(DAY, 9), at(DAY, 10)).copy(calendarId = CALENDAR_ID + 1, isRetained = true, retainedColor = RETAINED_COLOR)
        every { eventDao.observeRetainedEventsOverlapping(any(), any()) } returns flowOf(listOf(retained))

        val events = repository.observeEvents(DAY).first()

        assertThat(events.map { Triple(it.eventId, it.isRetained, it.color) })
            .containsExactly(Triple(1L, true, RETAINED_COLOR), Triple(2L, false, COLOR)).inOrder()
        assertThat(events.map { it.isWritable }).containsExactly(false, true).inOrder()
    }

    @Test
    fun `일정이 걸친 날을 내되 연결한 캘린더의 회차는 맞춘 기간 안의 날만 낸다`() = runTest {
        every { eventDao.observeSyncState() } returns flowOf(syncState(DAY, DAY.plusDays(2)))
        // 맞춘 기간(DAY ~ DAY+1)의 끝 날에서 다음 날로 넘어가는 일정이다.
        val crossesRangeEnd = row(1, at(DAY.plusDays(1), 23), at(DAY.plusDays(2), 1))
        every { eventDao.observeEventsOverlapping(any(), any(), any()) } returns flowOf(listOf(crossesRangeEnd))
        val retainedBeforeRange = row(2, at(DAY.minusDays(3), 9), at(DAY.minusDays(3), 10)).copy(isRetained = true)
        every { eventDao.observeRetainedEventsOverlapping(any(), any()) } returns flowOf(listOf(retainedBeforeRange))

        val days = repository.observeDaysWithEvents(DAY.minusDays(7), DAY.plusDays(6)).first()

        assertThat(days).containsExactly(DAY.minusDays(3), DAY.plusDays(1))
    }

    private fun at(day: LocalDate, hour: Int): Long = LocalDateTime.of(day, LocalTime.of(hour, 0)).atZone(SEOUL).toInstant().toEpochMilli()

    private fun utc(day: LocalDate): Long = Instant.parse("${day}T00:00:00Z").toEpochMilli()

    private fun link() = CalendarLinkEntity(
        accountName = "a",
        accountType = "com.google",
        calendarId = CALENDAR_ID,
        calendarSyncId = null,
        isWritable = true,
    )

    private fun syncState(from: LocalDate, until: LocalDate) = EventSyncStateEntity(
        rangeStartMillis = at(from, 0),
        rangeEndMillis = at(until, 0),
        rangeTimeZone = SEOUL.id,
        calendarColor = COLOR,
        fullHash = 0,
    )

    private fun row(id: Long, begin: Long, end: Long, isAllDay: Boolean = false) = EventEntity(
        eventId = id,
        calendarId = CALENDAR_ID,
        originalStartMillis = EventEntity.ORIGINAL_START_OF_NON_RECURRING_EVENT,
        beginMillis = begin,
        endMillis = end,
        isAllDay = isAllDay,
        timeZone = null,
        originalEventId = null,
        iCalUid = null,
        syncId = null,
        originalSyncId = null,
        title = "e$id",
        location = null,
        description = null,
        rrule = null,
        contentHash = 0,
    )
}
