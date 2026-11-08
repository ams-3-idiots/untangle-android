package com.untangle.core.calendar

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.untangle.core.calendar.model.CalendarInstance
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.IdentityKeyKind
import com.google.common.truth.Truth.assertThat
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceCalendarDataSourceTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val dataSource = DeviceCalendarDataSource(app)

    private val googleInfo = CalendarInfo("me@gmail.com", "com.google", "me@gmail.com", null)
    private val localInfo = CalendarInfo("Phone", CalendarContract.ACCOUNT_TYPE_LOCAL, null, 2L)

    @Before
    fun setUp() {
        FakeCalendarProvider.reset()
        Robolectric.setupContentProvider(FakeCalendarProvider::class.java, CalendarContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        FakeCalendarProvider.calendars += calendar(1, "me@gmail.com", "com.google", calSync1 = "me@gmail.com", access = Calendars.CAL_ACCESS_OWNER, primary = 1)
        FakeCalendarProvider.calendars += calendar(2, "Phone", CalendarContract.ACCOUNT_TYPE_LOCAL, syncId = "ignored", access = Calendars.CAL_ACCESS_OWNER)
        FakeCalendarProvider.calendars += calendar(3, "samsung", "com.osp.app.signin", syncId = "s-1", calSync1 = "ignored", access = Calendars.CAL_ACCESS_CONTRIBUTOR)
        FakeCalendarProvider.calendars += calendar(4, "me@gmail.com", "com.google", calSync1 = "holidays", access = Calendars.CAL_ACCESS_READ)
        FakeCalendarProvider.calendars += calendar(5, "me@gmail.com", "com.google", calSync1 = "busy", access = Calendars.CAL_ACCESS_FREEBUSY)
        FakeCalendarProvider.calendars += calendar(6, "me@gmail.com", "com.google", calSync1 = "gone", access = Calendars.CAL_ACCESS_OWNER, deleted = 1)
        FakeCalendarProvider.calendars += calendar(7, "ex", "com.exchange", access = Calendars.CAL_ACCESS_OWNER)
    }

    @Test
    fun `목록은 계정 유형과 쓰기 권한을 가리지 않고 읽을 수 있는 캘린더를 모두 돌려준다`() = runTest {
        val calendars = dataSource.listCalendars()

        assertThat(calendars.map { it.info.calendarSyncId ?: it.info.deviceCalendarId?.toString() ?: "none" })
            .containsExactly("me@gmail.com", "2", "s-1", "holidays", "none")
        assertThat(calendars.map { it.isWritable }).containsExactly(true, true, true, false, true).inOrder()
        assertThat(calendars.map { it.isLocal }).containsExactly(false, true, false, false, false).inOrder()
        assertThat(calendars.first().isPrimary).isTrue()
    }

    @Test
    fun `조회는 목록과 같은 판정을 돌려준다`() = runTest {
        val calendars = dataSource.listCalendars()

        calendars.filter { it.info.calendarSyncId != null || it.info.deviceCalendarId != null }.forEach {
            assertThat(dataSource.findCalendar(it.info)).isEqualTo(it)
        }
    }

    @Test
    fun `목록에 들어가지 않거나 식별값이 없는 캘린더는 조회에서 null이다`() = runTest {
        listOf(
            googleInfo.copy(calendarSyncId = "busy"),
            googleInfo.copy(calendarSyncId = "gone"),
            CalendarInfo("ex", "com.exchange", null, null),
            localInfo.copy(deviceCalendarId = 99L),
            // 번호가 다른 계정의 캘린더에 재사용되어도 계정이 다르면 찾지 않는다.
            localInfo.copy(accountName = "Other"),
        ).forEach { assertThat(dataSource.findCalendar(it)).isNull() }
    }

    @Test
    fun `로컬 캘린더는 기기 안 번호로 찾아 그 캘린더의 회차를 읽는다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 1, calendarId = 1)
        FakeCalendarProvider.instances += instance(eventId = 2, calendarId = 2)

        val result = dataSource.readInstances(localInfo, 0, 100)!!

        assertThat(result.map { it.eventId }).containsExactly(2L)
    }

    @Test
    fun `회차 읽기는 끝을 포함하지 않는 기간을 제공자의 포함 범위로 바꾼다`() = runTest {
        dataSource.readInstances(googleInfo, 1_000, 2_000)

        assertThat(FakeCalendarProvider.lastInstanceUri!!.pathSegments.takeLast(2)).containsExactly("1000", "1999").inOrder()
    }

    @Test
    fun `iCalUID가 있는 반복 회차는 그 값과 자기 시작 시각으로 가린다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 1, begin = 500, uid = "uid-1", rrule = "FREQ=DAILY", syncId = "sync-1")

        val result = readOne()

        assertThat(result.identityKey).isEqualTo("uid-1")
        assertThat(result.identityKeyKind).isEqualTo(IdentityKeyKind.ICAL_UID)
        assertThat(result.originalStartMillis).isEqualTo(500)
        assertThat(result.syncId).isEqualTo("sync-1")
    }

    @Test
    fun `반복이 아닌 일정은 회차 원래 시작 시각이 비어 있다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 1, uid = "uid-1")

        assertThat(readOne().originalStartMillis).isNull()
        assertThat(readOne().originalEventId).isNull()
    }

    @Test
    fun `예외 회차는 원래 시작 시각과 원래 일정의 iCalUID를 쓴다`() = runTest {
        FakeCalendarProvider.events[10L] = "parent-uid"
        FakeCalendarProvider.instances += instance(eventId = 11, begin = 700, originalId = "10", originalInstanceTime = 600)

        val result = readOne()

        assertThat(result.identityKey).isEqualTo("parent-uid")
        assertThat(result.identityKeyKind).isEqualTo(IdentityKeyKind.ICAL_UID)
        assertThat(result.originalStartMillis).isEqualTo(600)
        assertThat(result.originalEventId).isEqualTo(10)
        assertThat(result.rrule).isNull()
    }

    @Test
    fun `같은 반복 일정의 회차와 예외 회차는 같은 대체 키를 갖는다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 10, begin = 1, rrule = "FREQ=DAILY")
        FakeCalendarProvider.instances += instance(eventId = 10, begin = 2, rrule = "FREQ=DAILY")
        FakeCalendarProvider.instances += instance(eventId = 11, begin = 3, originalId = "10", originalInstanceTime = 3)
        FakeCalendarProvider.instances += instance(eventId = 12, begin = 4)

        val result = dataSource.readInstances(googleInfo, 0, 100)!!

        assertThat(result.map { it.identityKeyKind }.toSet()).containsExactly(IdentityKeyKind.FALLBACK)
        assertThat(result.take(3).map { it.identityKey }.toSet()).hasSize(1)
        assertThat(result[3].identityKey).isNotEqualTo(result[0].identityKey)
        assertThat(result[0].identityKey).doesNotContain("gmail")
    }

    @Test
    fun `iCalUID가 없으면 서버 식별값으로 키를 만들고 예외 회차는 원래 일정의 식별값을 쓴다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 10, begin = 1, rrule = "FREQ=DAILY", syncId = "g-10")
        FakeCalendarProvider.instances += instance(eventId = 11, begin = 2, originalId = "10", originalInstanceTime = 2, syncId = "g-10_20251106", originalSyncId = "g-10")
        FakeCalendarProvider.instances += instance(eventId = 12, begin = 3, originalId = "10", originalInstanceTime = 3, syncId = "g-12")

        val result = dataSource.readInstances(googleInfo, 0, 100)!!

        assertThat(result[0].identityKey).matches("sync-[0-9a-f]{32}-g-10")
        assertThat(result[1].identityKey).isEqualTo(result[0].identityKey)
        // 원래 일정의 식별값이 아직 없는 예외 회차는 자기 식별값이 아니라 기기 안 번호로 간다.
        assertThat(result[2].identityKey).matches("device-[0-9a-f]{32}-10")
        assertThat(result.map { it.identityKeyKind }.toSet()).containsExactly(IdentityKeyKind.FALLBACK)
    }

    @Test
    fun `대체 키를 단 일정에 iCalUID가 생기면 다음 읽기부터 iCalUID로 가린다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 1)
        assertThat(readOne().identityKeyKind).isEqualTo(IdentityKeyKind.FALLBACK)

        FakeCalendarProvider.instances.clear()
        FakeCalendarProvider.instances += instance(eventId = 1, uid = "uid-1")
        assertThat(readOne().identityKeyKind).isEqualTo(IdentityKeyKind.ICAL_UID)
    }

    @Test
    fun `종일 일정은 기기 시간대와 상관없이 UTC 자정 밀리초를 그대로 돌려준다`() = runTest {
        val utcMidnight = 1_762_387_200_000L
        FakeCalendarProvider.instances += instance(eventId = 1, begin = utcMidnight, allDay = 1, timeZone = "UTC")
        val original = TimeZone.getDefault()
        try {
            listOf("Asia/Seoul", "Pacific/Honolulu").forEach { zone ->
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                val result = dataSource.readInstances(googleInfo, 0, Long.MAX_VALUE)!!.single()
                assertThat(result.beginMillis).isEqualTo(utcMidnight)
                assertThat(result.isAllDay).isTrue()
            }
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun `연결한 캘린더가 사라지면 빈 목록이 아니라 null이다`() = runTest {
        FakeCalendarProvider.calendars.clear()

        assertThat(dataSource.readInstances(googleInfo, 0, 100)).isNull()
    }

    @Test
    fun `제공자가 응답하지 않으면 빈 목록이 아니라 예외다`() = runTest {
        FakeCalendarProvider.returnNullInstances = true

        assertThrows(IllegalStateException::class.java) { runBlocking { dataSource.readInstances(googleInfo, 0, 100) } }
    }

    @Test
    fun `일정이 없는 기간은 빈 목록이다`() = runTest {
        assertThat(dataSource.readInstances(googleInfo, 0, 100)).isEmpty()
    }

    @Test
    fun `기간 시작 시각에 끝난 회차는 빼고, 시작 시각의 길이 0인 회차는 남긴다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 1, begin = 0, end = 100)
        FakeCalendarProvider.instances += instance(eventId = 2, begin = 100, end = 100)
        FakeCalendarProvider.instances += instance(eventId = 3, begin = 50, end = 150)

        val result = dataSource.readInstances(googleInfo, 100, 200)!!

        assertThat(result.map { it.eventId }).containsExactly(2L, 3L)
    }

    @Test
    fun `권한이 없으면 모든 읽기와 관찰이 SecurityException을 던진다`() = runTest {
        shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR)

        assertThrows(SecurityException::class.java) { runBlocking { dataSource.listCalendars() } }
        assertThrows(SecurityException::class.java) { runBlocking { dataSource.findCalendar(googleInfo) } }
        assertThrows(SecurityException::class.java) { runBlocking { dataSource.readInstances(googleInfo, 0, 100) } }
        dataSource.observeChanges().test {
            assertThat(awaitError()).isInstanceOf(SecurityException::class.java)
        }
    }

    @Test
    fun `일정이 바뀌면 내용 없이 신호만 내놓는다`() = runTest {
        dataSource.observeChanges().test {
            app.contentResolver.notifyChange(CalendarContract.CONTENT_URI, null)
            assertThat(awaitItem()).isEqualTo(Unit)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private suspend fun readOne(): CalendarInstance =
        dataSource.readInstances(googleInfo, 0, 1_000)!!.single()

    private fun calendar(
        id: Long,
        name: String,
        type: String,
        syncId: String? = null,
        calSync1: String? = null,
        access: Int,
        primary: Int = 0,
        deleted: Int = 0,
    ) = mapOf(
        Calendars._ID to id,
        Calendars.ACCOUNT_NAME to name,
        Calendars.ACCOUNT_TYPE to type,
        Calendars._SYNC_ID to syncId,
        Calendars.CAL_SYNC1 to calSync1,
        Calendars.CALENDAR_ACCESS_LEVEL to access,
        Calendars.IS_PRIMARY to primary,
        Calendars.DELETED to deleted,
    )

    private fun instance(
        eventId: Long,
        begin: Long = 100,
        end: Long = begin + 10,
        uid: String? = null,
        rrule: String? = null,
        originalId: String? = null,
        originalInstanceTime: Long? = null,
        syncId: String? = null,
        originalSyncId: String? = null,
        allDay: Int = 0,
        timeZone: String? = "Asia/Seoul",
        calendarId: Long = 1,
    ) = mapOf(
        Instances.CALENDAR_ID to calendarId,
        Instances.EVENT_ID to eventId,
        Instances.BEGIN to begin,
        Instances.END to end,
        Instances.ALL_DAY to allDay,
        Instances.EVENT_TIMEZONE to timeZone,
        Instances.RRULE to rrule,
        Instances.ORIGINAL_ID to originalId,
        Instances.ORIGINAL_INSTANCE_TIME to originalInstanceTime,
        Instances.UID_2445 to uid,
        Events._SYNC_ID to syncId,
        Instances.ORIGINAL_SYNC_ID to originalSyncId,
    )
}

class FakeCalendarProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        return when {
            uri.toString().startsWith(Instances.CONTENT_URI.toString()) -> {
                lastInstanceUri = uri
                val rows = if (selection == "${Instances.CALENDAR_ID}=?") {
                    instances.filter { it[Instances.CALENDAR_ID].toString() == selectionArgs!!.single() }
                } else {
                    instances
                }
                if (returnNullInstances) null else cursor(projection!!, rows)
            }
            uri == Calendars.CONTENT_URI -> cursor(projection!!, calendars)
            uri == Events.CONTENT_URI -> cursor(
                projection!!,
                selectionArgs!!.mapNotNull { id ->
                    events[id.toLong()]?.let { mapOf(Events._ID to id.toLong(), Events.UID_2445 to it) }
                },
            )
            else -> error("예상하지 않은 uri: $uri")
        }
    }

    private fun cursor(projection: Array<out String>, rows: List<Map<String, Any?>>) =
        MatrixCursor(projection).apply {
            rows.forEach { row -> addRow(projection.map { row[it] }) }
        }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        val calendars = mutableListOf<Map<String, Any?>>()
        val instances = mutableListOf<Map<String, Any?>>()
        val events = mutableMapOf<Long, String>()
        var lastInstanceUri: Uri? = null
        var returnNullInstances = false

        fun reset() {
            calendars.clear()
            instances.clear()
            events.clear()
            lastInstanceUri = null
            returnNullInstances = false
        }
    }
}
