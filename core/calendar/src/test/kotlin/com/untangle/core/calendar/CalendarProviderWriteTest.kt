package com.untangle.core.calendar

import android.Manifest
import android.accounts.Account
import android.app.Application
import android.content.ContentResolver
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.calendar.model.ProviderInstance.Companion.ORIGINAL_START_OF_NON_RECURRING_EVENT as NOT_RECURRING
import com.untangle.core.calendar.model.DeleteScope
import com.untangle.core.calendar.model.ChangedEvent
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.calendar.model.TimeRange
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarProviderWriteTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val reader = CalendarProviderReader(app)
    private val writer = CalendarProviderWriter(app, reader)

    private val googleInfo = CalendarInfo("me@gmail.com", "com.google", "me@gmail.com", 1L)
    private val samsungInfo = CalendarInfo("samsung", "com.osp.app.signin", "s-1", 3L)
    private val localInfo = CalendarInfo("Phone", CalendarContract.ACCOUNT_TYPE_LOCAL, null, 2L)

    @Before
    fun setUp() {
        FakeCalendarProvider.reset()
        Robolectric.setupContentProvider(FakeCalendarProvider::class.java, CalendarContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        FakeCalendarProvider.calendars += calendar(1, googleInfo, calSync1 = "me@gmail.com")
        FakeCalendarProvider.calendars += calendar(2, localInfo)
        FakeCalendarProvider.calendars += calendar(3, samsungInfo, syncId = "s-1")
        ContentResolver.setMasterSyncAutomatically(true)
        listOf(googleInfo, samsungInfo).forEach {
            ContentResolver.setSyncAutomatically(Account(it.accountName, it.accountType), CalendarContract.AUTHORITY, true)
        }
    }

    @Test
    fun `iCalUID로 반복이 아닌 일정의 지금 값을 다시 읽는다`() = runTest {
        single(id = 1, uid = "u1")

        val result = checkNotNull(reader.lookupEvent(googleInfo, EventKey(1, NOT_RECURRING, null)))

        assertThat(result.title).isEqualTo("제목")
        assertThat(result.beginMillis).isEqualTo(100)
        assertThat(result.originalStartMillis).isEqualTo(NOT_RECURRING)
    }

    @Test
    fun `읽은 반복 회차의 일정 번호와 원래 시작 시각으로 다시 읽고 고친다`() = runTest {
        recurring(id = 10, uid = null, begins = listOf(100, 600))
        val key = checkNotNull(reader.loadInstances(googleInfo, TimeRange(0, 1_000)))[1].key()

        val read = checkNotNull(reader.lookupEvent(googleInfo, key))
        assertThat(read.originalStartMillis).isEqualTo(600)
        assertThat(read.rrule).isEqualTo("FREQ=DAILY")

        writer.updateEvent(googleInfo, ChangedEvent(key, title = "새 제목"))
        assertThat(exceptionOf(10).single()[Events.TITLE]).isEqualTo("새 제목")
    }

    @Test
    fun `반복 일정의 한 회차를 고치면 그 회차의 예외 회차만 생기고 원래 일정은 그대로다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))
        val before = event(10).toMap()

        writer.updateEvent(googleInfo, ChangedEvent(EventKey(10, 600, null), startMillis = 650, endMillis = 700))

        assertThat(event(10)).isEqualTo(before)
        val exception = exceptionOf(10).single()
        assertThat(exception[Events.ORIGINAL_INSTANCE_TIME]).isEqualTo(600L)
        assertThat(exception[Events.DTSTART]).isEqualTo(650L)
        assertThat(exception[Events.DTEND]).isEqualTo(700L)
        assertThat(exception[Events.TITLE]).isEqualTo("반복")
        assertThat(exception[Events.STATUS]).isEqualTo(Events.STATUS_CONFIRMED)
    }

    @Test
    fun `미정인 반복 일정의 회차를 고치면 예외 회차도 미정이다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600), status = Events.STATUS_TENTATIVE)

        writer.updateEvent(googleInfo, ChangedEvent(EventKey(10, 600, null), title = "새 제목"))

        assertThat(exceptionOf(10).single()[Events.STATUS]).isEqualTo(Events.STATUS_TENTATIVE)
    }

    @Test
    fun `반복 회차의 제목만 고치면 그 회차의 시작과 끝은 그대로다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))

        writer.updateEvent(googleInfo, ChangedEvent(EventKey(10, 600, null), title = "새 제목"))

        val exception = exceptionOf(10).single()
        assertThat(exception.strings(Events.DTSTART, Events.DTEND, Events.TITLE)).containsExactly("600", "610", "새 제목").inOrder()
    }

    @Test
    fun `반복 회차의 시작만 고치면 끝은 지금 회차의 값으로 둔다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))

        writer.updateEvent(googleInfo, ChangedEvent(EventKey(10, 600, null), startMillis = 605))

        assertThat(exceptionOf(10).single().strings(Events.DTSTART, Events.DTEND)).containsExactly("605", "610").inOrder()
    }

    @Test
    fun `RRULE 없는 원래 일정의 회차는 제공자가 예외 회차를 거절해 일정 없음이다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))
        event(10)[Events.RRULE] = null
        event(10)[Events.RDATE] = "19700101T000000Z"

        assertFails<CalendarEventNotFoundException> {
            writer.updateEvent(googleInfo, ChangedEvent(EventKey(10, 600, null), title = "x"))
        }
    }

    @Test
    fun `이미 예외 회차인 회차는 그 행을 고친다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100))
        exception(id = 11, masterId = 10, originalStart = 600, begin = 700)

        writer.updateEvent(googleInfo, ChangedEvent(EventKey(11, 600, 10), title = "예외 고침"))

        assertThat(event(11)[Events.TITLE]).isEqualTo("예외 고침")
        assertThat(exceptionOf(10)).hasSize(1)
    }

    @Test
    fun `읽은 뒤 예외 회차가 생긴 회차를 원래 일정 번호로 쓰면 예외 회차를 또 만들지 않고 일정 없음이다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100))
        exception(id = 11, masterId = 10, originalStart = 600, begin = 700)
        val snapshot = FakeCalendarProvider.events.map { it.toMap() }

        assertFails<CalendarEventNotFoundException> {
            writer.updateEvent(googleInfo, ChangedEvent(EventKey(10, 600, null), title = "x"))
        }
        assertFails<CalendarEventNotFoundException> {
            writer.deleteEvent(googleInfo, EventKey(10, 600, null), DeleteScope.OCCURRENCE)
        }
        assertThat(FakeCalendarProvider.events.map { it.toMap() }).isEqualTo(snapshot)
    }

    @Test
    fun `반복이 아닌 일정은 넘긴 항목만 고친다`() = runTest {
        single(id = 1, uid = "u1")

        writer.updateEvent(googleInfo, ChangedEvent(EventKey(1, NOT_RECURRING, null), description = "메모"))

        assertThat(event(1)[Events.DESCRIPTION]).isEqualTo("메모")
        assertThat(event(1)[Events.TITLE]).isEqualTo("제목")
    }

    @Test
    fun `다른 앱에서 지운 회차나 사라진 일정은 쓰지 않고 일정 없음이다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100))
        exception(id = 11, masterId = 10, originalStart = 600, begin = 600, status = Events.STATUS_CANCELED)
        single(id = 1, uid = "gone")
        event(1)[Events.DELETED] = 1
        val snapshot = FakeCalendarProvider.events.map { it.toMap() }

        listOf(
            EventKey(10, 600, null),
            EventKey(10, 900, null),
            EventKey(11, 900, 10),
            EventKey(1, NOT_RECURRING, null),
            EventKey(99, NOT_RECURRING, null),
        ).forEach { key ->
            assertThat(reader.lookupEvent(googleInfo, key)).isNull()
            assertFails<CalendarEventNotFoundException> { writer.updateEvent(googleInfo, ChangedEvent(key, title = "x")) }
            assertFails<CalendarEventNotFoundException> { writer.deleteEvent(googleInfo, key, DeleteScope.OCCURRENCE) }
        }
        listOf(EventKey(1, NOT_RECURRING, null), EventKey(99, NOT_RECURRING, null)).forEach { key ->
            assertFails<CalendarEventNotFoundException> { writer.deleteEvent(googleInfo, key, DeleteScope.SERIES) }
        }
        assertThat(FakeCalendarProvider.events.map { it.toMap() }).isEqualTo(snapshot)
    }

    @Test
    fun `연결한 캘린더가 아닌 캘린더의 일정은 쓰지 않고 일정 없음이다`() = runTest {
        single(id = 1, uid = "u3", calendarId = 3)
        single(id = 2, uid = null, calendarId = 3)
        val otherKey = checkNotNull(reader.loadInstances(samsungInfo, TimeRange(0, 1_000)))
            .single { it.eventId == 2L }.key()

        listOf(EventKey(1, NOT_RECURRING, null), otherKey).forEach { key ->
            assertFails<CalendarEventNotFoundException> { writer.updateEvent(googleInfo, ChangedEvent(key, title = "x")) }
            assertFails<CalendarEventNotFoundException> { writer.deleteEvent(googleInfo, key, DeleteScope.OCCURRENCE) }
        }
        assertThat(event(1)[Events.TITLE]).isEqualTo("제목")
        assertThat(event(2)[Events.DELETED]).isNull()
    }

    @Test
    fun `동기화 계정의 동기화가 꺼져 있으면 Google이든 아니든 쓰지 않고 동기화 꺼짐이다`() = runTest {
        single(id = 1, uid = "g", calendarId = 1)
        single(id = 2, uid = "s", calendarId = 3)
        val snapshot = FakeCalendarProvider.events.map { it.toMap() }

        suspend fun assertBlocked() {
            listOf(googleInfo to 1L, samsungInfo to 2L).forEach { (ref, eventId) ->
                val key = EventKey(eventId, NOT_RECURRING, null)
                assertFails<CalendarSyncDisabledException> { writer.updateEvent(ref, ChangedEvent(key, title = "x")) }
                assertFails<CalendarSyncDisabledException> { writer.deleteEvent(ref, key, DeleteScope.SERIES) }
            }
            assertThat(FakeCalendarProvider.events.map { it.toMap() }).isEqualTo(snapshot)
        }

        ContentResolver.setMasterSyncAutomatically(false)
        assertBlocked()

        ContentResolver.setMasterSyncAutomatically(true)
        listOf(googleInfo, samsungInfo).forEach {
            ContentResolver.setSyncAutomatically(Account(it.accountName, it.accountType), CalendarContract.AUTHORITY, false)
        }
        assertBlocked()
    }

    @Test
    fun `반복 회차를 고치면 만든 예외 회차의 키를 돌려주고, 그 키로 다시 고치면 같은 예외 회차의 시각만 바뀐다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))

        val written = writer.updateEvent(googleInfo, ChangedEvent(EventKey(10, 600, null), startMillis = 650, endMillis = 700))
        val exception = exceptionOf(10).single()
        assertThat(written).isEqualTo(EventKey(exception[Events._ID] as Long, 600, 10))

        val again = writer.updateEvent(googleInfo, ChangedEvent(written, startMillis = 600, endMillis = 640))

        assertThat(again).isEqualTo(written)
        val restored = exceptionOf(10).single()
        assertThat(restored[Events._ID]).isEqualTo(exception[Events._ID])
        assertThat(restored[Events.DTSTART]).isEqualTo(600L)
        assertThat(restored[Events.DTEND]).isEqualTo(640L)
        assertThat(restored[Events.TITLE]).isEqualTo("반복")
    }

    @Test
    fun `연결한 캘린더가 기기에 없으면 쓰지 않고 캘린더 없음이다`() = runTest {
        single(id = 1, uid = "u1")
        val gone = googleInfo.copy(calendarSyncId = "gone@gmail.com")
        val key = EventKey(1, NOT_RECURRING, null)

        assertFails<CalendarNotFoundException> { writer.updateEvent(gone, ChangedEvent(key, startMillis = 5)) }
        assertFails<CalendarNotFoundException> { writer.deleteEvent(gone, key, DeleteScope.SERIES) }
        assertThat(event(1)[Events.DELETED]).isNull()
    }

    @Test
    fun `로컬 캘린더는 자동 동기화가 꺼져 있어도 고치고 지운다`() = runTest {
        ContentResolver.setMasterSyncAutomatically(false)
        single(id = 1, uid = "l", calendarId = 2)
        val key = EventKey(1, NOT_RECURRING, null)

        writer.updateEvent(localInfo, ChangedEvent(key, title = "고침"))
        writer.deleteEvent(localInfo, key, DeleteScope.SERIES)

        assertThat(event(1)[Events.DELETED]).isEqualTo(1)
    }

    @Test
    fun `반복이 아닌 일정은 회차 하나만 지워도 그 일정을 지운다`() = runTest {
        single(id = 1, uid = "u1")

        writer.deleteEvent(googleInfo, EventKey(1, NOT_RECURRING, null), DeleteScope.OCCURRENCE)

        assertThat(event(1)[Events.DELETED]).isEqualTo(1)
    }

    @Test
    fun `반복 일정의 회차 하나를 지우면 취소된 예외 회차만 쓰고 원래 일정은 그대로다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))
        val before = event(10).toMap()

        writer.deleteEvent(googleInfo, EventKey(10, 600, null), DeleteScope.OCCURRENCE)

        assertThat(event(10)).isEqualTo(before)
        val exception = exceptionOf(10).single()
        assertThat(exception[Events.ORIGINAL_INSTANCE_TIME]).isEqualTo(600L)
        assertThat(exception[Events.STATUS]).isEqualTo(Events.STATUS_CANCELED)
    }

    @Test
    fun `이미 예외 회차인 회차를 지우면 그 행을 취소로 바꾼다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100))
        exception(id = 11, masterId = 10, originalStart = 600, begin = 700, status = Events.STATUS_TENTATIVE)

        writer.deleteEvent(googleInfo, EventKey(11, 600, 10), DeleteScope.OCCURRENCE)

        assertThat(event(11)[Events.STATUS]).isEqualTo(Events.STATUS_CANCELED)
        assertThat(exceptionOf(10)).hasSize(1)
    }

    @Test
    fun `반복 전체를 지우면 동기화된 예외 회차도 직접 지운다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100))
        event(10)[Events._SYNC_ID] = "g-10"
        exception(id = 11, masterId = 10, originalStart = 600, begin = 700)
        event(11)[Events._SYNC_ID] = "g-10_600"

        writer.deleteEvent(googleInfo, EventKey(10, 100, null), DeleteScope.SERIES)

        assertThat(listOf(event(10), event(11)).map { it[Events.DELETED] }).containsExactly(1, 1)
    }

    private suspend inline fun <reified T : Throwable> assertFails(block: suspend () -> Unit) {
        assertThat(runCatching { block() }.exceptionOrNull()).isInstanceOf(T::class.java)
    }

    private fun ProviderInstance.key() = EventKey(eventId, originalStartMillis, originalEventId)

    private fun event(id: Long) = FakeCalendarProvider.events.single { it[Events._ID] == id }

    private fun exceptionOf(masterId: Long) = FakeCalendarProvider.events.filter { it[Events.ORIGINAL_ID] == masterId.toString() }

    private fun Map<String, Any?>.strings(vararg columns: String) = columns.map { this[it]?.toString() }

    private fun single(id: Long, uid: String?, calendarId: Long = 1) {
        FakeCalendarProvider.events += mutableMapOf(
            Events._ID to id,
            Events.CALENDAR_ID to calendarId,
            Events.DTSTART to 100L,
            Events.DTEND to 110L,
            Events.EVENT_TIMEZONE to "Asia/Seoul",
            Events.TITLE to "제목",
            Events.EVENT_LOCATION to "장소",
            Events.DESCRIPTION to "설명",
            Events.UID_2445 to uid,
        )
        FakeCalendarProvider.instances += instance(id, calendarId, begin = 100, uid = uid)
    }

    private fun recurring(id: Long, uid: String?, begins: List<Long>, status: Int = Events.STATUS_CONFIRMED) {
        FakeCalendarProvider.events += mutableMapOf(
            Events._ID to id,
            Events.CALENDAR_ID to 1L,
            Events.DTSTART to begins.first(),
            Events.DURATION to "P10S",
            Events.EVENT_TIMEZONE to "Asia/Seoul",
            Events.TITLE to "반복",
            Events.RRULE to "FREQ=DAILY",
            Events.STATUS to status,
            Events.UID_2445 to uid,
        )
        begins.forEach { FakeCalendarProvider.instances += instance(id, 1, it, uid, rrule = "FREQ=DAILY", status = status) }
    }

    private fun exception(id: Long, masterId: Long, originalStart: Long, begin: Long, status: Int = Events.STATUS_CONFIRMED) {
        FakeCalendarProvider.events += mutableMapOf(
            Events._ID to id,
            Events.CALENDAR_ID to 1L,
            Events.ORIGINAL_ID to masterId.toString(),
            Events.ORIGINAL_INSTANCE_TIME to originalStart,
            Events.DTSTART to begin,
            Events.DTEND to begin + 10,
            Events.EVENT_TIMEZONE to "Asia/Seoul",
            Events.TITLE to "예외",
            Events.STATUS to status,
        )
        if (status != Events.STATUS_CANCELED) {
            FakeCalendarProvider.instances += instance(id, 1, begin, uid = null, originalId = masterId, originalStart = originalStart)
        }
    }

    private fun instance(
        eventId: Long,
        calendarId: Long,
        begin: Long,
        uid: String?,
        rrule: String? = null,
        originalId: Long? = null,
        originalStart: Long? = null,
        status: Int? = null,
    ) = mapOf(
        Instances.CALENDAR_ID to calendarId,
        Instances.EVENT_ID to eventId,
        Instances.BEGIN to begin,
        Instances.END to begin + 10,
        Instances.TITLE to "제목",
        Instances.RRULE to rrule,
        Instances.ORIGINAL_ID to originalId?.toString(),
        Instances.ORIGINAL_INSTANCE_TIME to originalStart,
        Instances.UID_2445 to uid,
        Instances.STATUS to status,
    )

    private fun calendar(id: Long, info: CalendarInfo, syncId: String? = null, calSync1: String? = null) = mapOf(
        Calendars._ID to id,
        Calendars.ACCOUNT_NAME to info.accountName,
        Calendars.ACCOUNT_TYPE to info.accountType,
        Calendars._SYNC_ID to syncId,
        Calendars.CAL_SYNC1 to calSync1,
        Calendars.CALENDAR_ACCESS_LEVEL to Calendars.CAL_ACCESS_OWNER,
    )
}
