package com.untangle.core.calendar

import android.Manifest
import android.accounts.Account
import android.app.Application
import android.content.ContentResolver
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.CalendarContract.Reminders
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.calendar.model.ProviderInstance.Companion.ORIGINAL_START_OF_NON_RECURRING_EVENT as NOT_RECURRING
import com.untangle.core.calendar.model.DeleteScope
import com.untangle.core.calendar.model.EventChange
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.calendar.model.TimeRange
import com.untangle.core.calendar.model.WholeDeletion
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

        val result = checkNotNull(reader.lookupEvent(googleInfo, EventKey(1, NOT_RECURRING)))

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

        reader.updateEvent(googleInfo, key, EventChange(title = "새 제목"))
        assertThat(exceptionOf(10).single()[Events.TITLE]).isEqualTo("새 제목")
    }

    @Test
    fun `반복 일정의 한 회차를 고치면 그 회차의 예외 회차만 생기고 원래 일정은 그대로다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))
        val before = event(10).toMap()

        reader.updateEvent(googleInfo, EventKey(10, 600), EventChange(startMillis = 650, endMillis = 700))

        assertThat(event(10)).isEqualTo(before)
        val exception = exceptionOf(10).single()
        assertThat(exception[Events.ORIGINAL_INSTANCE_TIME]).isEqualTo(600L)
        assertThat(exception[Events.DTSTART]).isEqualTo(650L)
        assertThat(exception[Events.DTEND]).isEqualTo(700L)
        assertThat(exception[Events.TITLE]).isEqualTo("반복")
        assertThat(exception[Events.STATUS]).isEqualTo(Events.STATUS_CONFIRMED)
    }

    @Test
    fun `반복 회차의 제목만 고치면 그 회차의 시작과 끝은 그대로다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))

        reader.updateEvent(googleInfo, EventKey(10, 600), EventChange(title = "새 제목"))

        val exception = exceptionOf(10).single()
        assertThat(exception.strings(Events.DTSTART, Events.DTEND, Events.TITLE)).containsExactly("600", "610", "새 제목").inOrder()
    }

    @Test
    fun `반복 회차의 시작만 고치면 끝은 지금 회차의 값으로 둔다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))

        reader.updateEvent(googleInfo, EventKey(10, 600), EventChange(startMillis = 605))

        assertThat(exceptionOf(10).single().strings(Events.DTSTART, Events.DTEND)).containsExactly("605", "610").inOrder()
    }

    @Test
    fun `RRULE 없는 원래 일정의 회차는 제공자가 예외 회차를 거절해 일정 없음이다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))
        event(10)[Events.RRULE] = null
        event(10)[Events.RDATE] = "19700101T000000Z"

        assertFails<CalendarEventNotFoundException> {
            reader.updateEvent(googleInfo, EventKey(10, 600), EventChange(title = "x"))
        }
    }

    @Test
    fun `이미 예외 회차인 회차는 그 행을 고친다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100))
        exception(id = 11, masterId = 10, originalStart = 600, begin = 700)

        // 읽은 뒤 생긴 예외 회차는 원래 일정 번호로, 예외 회차를 읽었으면 그 번호로 찾는다.
        reader.updateEvent(googleInfo, EventKey(10, 600), EventChange(location = "카페"))
        reader.updateEvent(googleInfo, EventKey(11, 600), EventChange(title = "예외 고침"))

        assertThat(event(11).strings(Events.EVENT_LOCATION, Events.TITLE)).containsExactly("카페", "예외 고침").inOrder()
        assertThat(exceptionOf(10)).hasSize(1)
    }

    @Test
    fun `반복이 아닌 일정은 넘긴 항목만 고친다`() = runTest {
        single(id = 1, uid = "u1")

        reader.updateEvent(googleInfo, EventKey(1, NOT_RECURRING), EventChange(description = "메모"))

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
            EventKey(10, 600),
            EventKey(10, 900),
            EventKey(11, 900),
            EventKey(1, NOT_RECURRING),
            EventKey(99, NOT_RECURRING),
        ).forEach { key ->
            assertThat(reader.lookupEvent(googleInfo, key)).isNull()
            assertFails<CalendarEventNotFoundException> { reader.updateEvent(googleInfo, key, EventChange(title = "x")) }
            assertFails<CalendarEventNotFoundException> { reader.deleteEvent(googleInfo, key, DeleteScope.SERIES) }
        }
        assertThat(FakeCalendarProvider.events.map { it.toMap() }).isEqualTo(snapshot)
    }

    @Test
    fun `연결한 캘린더가 아닌 캘린더의 일정은 쓰지 않고 일정 없음이다`() = runTest {
        single(id = 1, uid = "u3", calendarId = 3)
        single(id = 2, uid = null, calendarId = 3)
        val otherKey = checkNotNull(reader.loadInstances(samsungInfo, TimeRange(0, 1_000)))
            .single { it.eventId == 2L }.key()

        listOf(EventKey(1, NOT_RECURRING), otherKey).forEach { key ->
            assertFails<CalendarEventNotFoundException> { reader.updateEvent(googleInfo, key, EventChange(title = "x")) }
            assertFails<CalendarEventNotFoundException> { reader.deleteEvent(googleInfo, key, DeleteScope.OCCURRENCE) }
        }
        assertThat(event(1)[Events.TITLE]).isEqualTo("제목")
        assertThat(event(2)[Events.DELETED]).isNull()
    }

    @Test
    fun `동기화 계정의 동기화가 꺼져 있으면 Google이든 아니든 쓰지 않고 동기화 꺼짐이다`() = runTest {
        single(id = 1, uid = "g", calendarId = 1)
        single(id = 2, uid = "s", calendarId = 3)
        val deleted = checkNotNull(reader.deleteEvent(googleInfo, EventKey(1, NOT_RECURRING), DeleteScope.SERIES))
        val snapshot = FakeCalendarProvider.events.map { it.toMap() }

        suspend fun assertBlocked() {
            listOf(googleInfo to 1L, samsungInfo to 2L).forEach { (ref, eventId) ->
                val key = EventKey(eventId, NOT_RECURRING)
                assertFails<CalendarSyncDisabledException> { reader.updateEvent(ref, key, EventChange(title = "x")) }
                assertFails<CalendarSyncDisabledException> { reader.deleteEvent(ref, key, DeleteScope.SERIES) }
            }
            assertFails<CalendarSyncDisabledException> { reader.restoreEvent(googleInfo, deleted) }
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
    fun `로컬 캘린더는 자동 동기화가 꺼져 있어도 고치고 지우고 되살린다`() = runTest {
        ContentResolver.setMasterSyncAutomatically(false)
        single(id = 1, uid = "l", calendarId = 2)
        val key = EventKey(1, NOT_RECURRING)

        reader.updateEvent(localInfo, key, EventChange(title = "고침"))
        val deleted = checkNotNull(reader.deleteEvent(localInfo, key, DeleteScope.SERIES))
        reader.restoreEvent(localInfo, deleted)
    }

    @Test
    fun `반복이 아닌 일정을 지우고 되살리면 같은 값과 iCalUID와 알림으로 다시 만든다`() = runTest {
        single(id = 1, uid = "u1")
        FakeCalendarProvider.reminders += mutableMapOf(Reminders.EVENT_ID to 1L, Reminders.MINUTES to 10, Reminders.METHOD to Reminders.METHOD_ALERT)
        val key = EventKey(1, NOT_RECURRING)

        val deleted = checkNotNull(reader.deleteEvent(googleInfo, key, DeleteScope.OCCURRENCE))
        assertThat(event(1)[Events.DELETED]).isEqualTo(1)

        reader.restoreEvent(googleInfo, deleted)
        val restored = FakeCalendarProvider.events.last()
        assertThat(restored.strings(Events.CALENDAR_ID, Events.UID_2445, Events.DTSTART, Events.DTEND, Events.TITLE, Events.EVENT_LOCATION, Events.DESCRIPTION))
            .containsExactly("1", "u1", "100", "110", "제목", "장소", "설명").inOrder()
        val reminder = FakeCalendarProvider.reminders.last()
        assertThat(reminder.strings(Reminders.EVENT_ID, Reminders.MINUTES, Reminders.METHOD))
            .containsExactly(restored[Events._ID].toString(), "10", Reminders.METHOD_ALERT.toString()).inOrder()
    }

    @Test
    fun `iCalUID가 없던 일정은 iCalUID 없이 되살린다`() = runTest {
        single(id = 1, uid = null)
        val key = checkNotNull(reader.loadInstances(googleInfo, TimeRange(0, 1_000))).single().key()

        val deleted = checkNotNull(reader.deleteEvent(googleInfo, key, DeleteScope.SERIES))
        reader.restoreEvent(googleInfo, deleted)

        assertThat(FakeCalendarProvider.events.last().containsKey(Events.UID_2445)).isFalse()
    }

    @Test
    fun `반복 일정의 회차 하나를 지우면 취소된 예외 회차를 쓰고 되살리면 그 예외 회차를 지운다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))
        val before = event(10).toMap()
        val key = EventKey(10, 600)

        val deleted = checkNotNull(reader.deleteEvent(googleInfo, key, DeleteScope.OCCURRENCE))

        assertThat(event(10)).isEqualTo(before)
        val exception = exceptionOf(10).single()
        assertThat(exception[Events.ORIGINAL_INSTANCE_TIME]).isEqualTo(600L)
        assertThat(exception[Events.STATUS]).isEqualTo(Events.STATUS_CANCELED)

        reader.restoreEvent(googleInfo, deleted)
        // 남기면 이후 반복 일정을 고쳐도 이 회차만 따라가지 않는다.
        assertThat(exception[Events.DELETED]).isEqualTo(1)
        assertThat(event(10)).isEqualTo(before)
    }

    @Test
    fun `반복 전체를 지우면 동기화된 예외 회차도 직접 지운다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100))
        event(10)[Events._SYNC_ID] = "g-10"
        exception(id = 11, masterId = 10, originalStart = 600, begin = 700)
        event(11)[Events._SYNC_ID] = "g-10_600"

        reader.deleteEvent(googleInfo, EventKey(10, 100), DeleteScope.SERIES)

        assertThat(listOf(event(10), event(11)).map { it[Events.DELETED] }).containsExactly(1, 1)
    }

    @Test
    fun `되살리다 실패하면 만든 일정을 지워 일부만 되살아나지 않는다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100))
        exception(id = 11, masterId = 10, originalStart = 600, begin = 700)
        val deleted = checkNotNull(reader.deleteEvent(googleInfo, EventKey(10, 100), DeleteScope.SERIES))
        // RRULE 없이 RDATE만 있는 원래 일정에는 제공자가 예외 회차를 만들지 않는다.
        (deleted as WholeDeletion).event.values.apply { putNull(Events.RRULE); put(Events.RDATE, "19700101T000000Z") }

        assertFails<IllegalStateException> { reader.restoreEvent(googleInfo, deleted) }

        assertThat(FakeCalendarProvider.events.filter { it[Events.DELETED] != 1 }).isEmpty()
    }

    @Test
    fun `지우고 되살리면 일정별 색상도 돌아온다`() = runTest {
        single(id = 1, uid = "u1")
        event(1)[Events.EVENT_COLOR] = 0xFF0000
        event(1)[Events.EVENT_COLOR_KEY] = "11"

        val deleted = checkNotNull(reader.deleteEvent(googleInfo, EventKey(1, NOT_RECURRING), DeleteScope.SERIES))
        reader.restoreEvent(googleInfo, deleted)

        assertThat(FakeCalendarProvider.events.last().strings(Events.EVENT_COLOR, Events.EVENT_COLOR_KEY))
            .containsExactly(0xFF0000.toString(), "11").inOrder()
    }

    @Test
    fun `이미 예외 회차인 회차를 지우고 되살리면 그 상태로 되돌린다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100))
        exception(id = 11, masterId = 10, originalStart = 600, begin = 700, status = Events.STATUS_TENTATIVE)
        val key = EventKey(10, 600)

        val deleted = checkNotNull(reader.deleteEvent(googleInfo, key, DeleteScope.OCCURRENCE))
        assertThat(event(11)[Events.STATUS]).isEqualTo(Events.STATUS_CANCELED)

        reader.restoreEvent(googleInfo, deleted)
        assertThat(event(11)[Events.STATUS]).isEqualTo(Events.STATUS_TENTATIVE)
        assertThat(exceptionOf(10)).hasSize(1)
    }

    @Test
    fun `반복 전체를 지우고 되살리면 반복 규칙과 원래 iCalUID와 예외 회차가 돌아온다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100, 600))
        exception(id = 11, masterId = 10, originalStart = 600, begin = 700)
        val key = EventKey(10, 100)

        val deleted = checkNotNull(reader.deleteEvent(googleInfo, key, DeleteScope.SERIES))
        assertThat(listOf(event(10), event(11)).map { it[Events.DELETED] }).containsExactly(1, 1)

        reader.restoreEvent(googleInfo, deleted)
        val (master, exception) = FakeCalendarProvider.events.takeLast(2)
        assertThat(master.strings(Events.UID_2445, Events.RRULE, Events.DURATION, Events.DTSTART))
            .containsExactly("r", "FREQ=DAILY", "P10S", "100").inOrder()
        assertThat(master.containsKey(Events.DTEND)).isFalse()
        assertThat(exception.strings(Events.ORIGINAL_ID, Events.ORIGINAL_INSTANCE_TIME, Events.DTSTART, Events.DTEND))
            .containsExactly(master[Events._ID].toString(), "600", "700", "710").inOrder()
    }

    @Test
    fun `반복 전체를 되살리면 예외 회차는 원래 일정이 아니라 자기 알림을 갖는다`() = runTest {
        recurring(id = 10, uid = "r", begins = listOf(100))
        exception(id = 11, masterId = 10, originalStart = 600, begin = 700)
        FakeCalendarProvider.reminders += mutableMapOf(Reminders.EVENT_ID to 10L, Reminders.MINUTES to 10, Reminders.METHOD to 1)
        FakeCalendarProvider.reminders += mutableMapOf(Reminders.EVENT_ID to 11L, Reminders.MINUTES to 30, Reminders.METHOD to 1)
        val deleted = checkNotNull(reader.deleteEvent(googleInfo, EventKey(10, 100), DeleteScope.SERIES))

        reader.restoreEvent(googleInfo, deleted)

        val (master, exception) = FakeCalendarProvider.events.takeLast(2)
        fun minutesOf(row: Map<String, Any?>) =
            FakeCalendarProvider.reminders.filter { it[Reminders.EVENT_ID].toString() == row[Events._ID].toString() }.map { it[Reminders.MINUTES].toString() }
        assertThat(minutesOf(master)).containsExactly("10")
        assertThat(minutesOf(exception)).containsExactly("30")
    }

    @Test
    fun `다른 캘린더에서 지운 결과는 되살리지 않는다`() = runTest {
        single(id = 1, uid = "u1")
        val deleted = checkNotNull(reader.deleteEvent(googleInfo, EventKey(1, NOT_RECURRING), DeleteScope.SERIES))
        val count = FakeCalendarProvider.events.size

        assertFails<CalendarEventNotFoundException> { reader.restoreEvent(localInfo, deleted) }
        assertThat(FakeCalendarProvider.events).hasSize(count)
    }

    private suspend inline fun <reified T : Throwable> assertFails(block: suspend () -> Unit) {
        assertThat(runCatching { block() }.exceptionOrNull()).isInstanceOf(T::class.java)
    }

    private fun ProviderInstance.key() = EventKey(eventId, originalStartMillis)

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

    private fun recurring(id: Long, uid: String?, begins: List<Long>) {
        FakeCalendarProvider.events += mutableMapOf(
            Events._ID to id,
            Events.CALENDAR_ID to 1L,
            Events.DTSTART to begins.first(),
            Events.DURATION to "P10S",
            Events.EVENT_TIMEZONE to "Asia/Seoul",
            Events.TITLE to "반복",
            Events.RRULE to "FREQ=DAILY",
            Events.STATUS to Events.STATUS_CONFIRMED,
            Events.UID_2445 to uid,
        )
        begins.forEach { FakeCalendarProvider.instances += instance(id, 1, it, uid, rrule = "FREQ=DAILY") }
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
