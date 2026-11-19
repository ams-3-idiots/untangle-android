package com.untangle.core.calendar

import android.app.Application
import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import androidx.test.core.app.ApplicationProvider
import com.untangle.core.calendar.model.ProviderInstance
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.TimeRange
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalendarProviderReaderTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val reader = CalendarProviderReader(app)

    private val googleInfo = CalendarInfo("me@gmail.com", "com.google", "me@gmail.com", 1L)
    private val localInfo = CalendarInfo("Phone", CalendarContract.ACCOUNT_TYPE_LOCAL, null, 2L)

    @Before
    fun setUp() {
        FakeCalendarProvider.reset()
        Robolectric.setupContentProvider(FakeCalendarProvider::class.java, CalendarContract.AUTHORITY)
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
        val calendars = reader.loadCalendars()

        assertThat(calendars.map { it.info.calendarSyncId })
            .containsExactly("me@gmail.com", null, "s-1", "holidays", null).inOrder()
        assertThat(calendars.map { it.info.deviceCalendarId }).containsExactly(1L, 2L, 3L, 4L, 7L).inOrder()
        assertThat(calendars.map { it.isWritable }).containsExactly(true, true, true, false, true).inOrder()
        assertThat(calendars.map { it.isLocal }).containsExactly(false, true, false, false, false).inOrder()
        assertThat(calendars.first().isPrimary).isTrue()
    }

    @Test
    fun `조회는 목록과 같은 판정을 돌려준다`() = runTest {
        val calendars = reader.loadCalendars()

        calendars.filter { it.isLocal || it.info.calendarSyncId != null }.forEach {
            assertThat(reader.lookupCalendar(it.info)).isEqualTo(it)
        }
    }

    @Test
    fun `목록에 들어가지 않거나 식별값이 없는 캘린더는 조회에서 null이다`() = runTest {
        listOf(
            googleInfo.copy(calendarSyncId = "busy"),
            googleInfo.copy(calendarSyncId = "gone"),
            CalendarInfo("ex", "com.exchange", null, 7L),
            localInfo.copy(deviceCalendarId = 99L),
            // 번호가 다른 계정의 캘린더에 재사용되어도 계정이 다르면 찾지 않는다.
            localInfo.copy(accountName = "Other"),
        ).forEach { assertThat(reader.lookupCalendar(it)).isNull() }
    }

    @Test
    fun `동기화 계정 캘린더는 기기 안 번호가 바뀌어도 식별값으로 찾는다`() = runTest {
        assertThat(reader.lookupCalendar(googleInfo.copy(deviceCalendarId = 42L))!!.info).isEqualTo(googleInfo)
    }

    @Test
    fun `로컬 캘린더는 기기 안 번호로 찾아 그 캘린더의 회차를 읽는다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 1, calendarId = 1)
        FakeCalendarProvider.instances += instance(eventId = 2, calendarId = 2)

        val result = reader.loadInstances(localInfo, TimeRange(0, 100))!!

        assertThat(result.map { it.eventId }).containsExactly(2L)
    }

    @Test
    fun `회차 읽기는 끝을 포함하지 않는 기간을 제공자의 포함 범위로 바꾼다`() = runTest {
        reader.loadInstances(googleInfo, TimeRange(1_000, 2_000))

        assertThat(FakeCalendarProvider.lastInstanceUri!!.pathSegments.takeLast(2)).containsExactly("1000", "1999").inOrder()
    }

    @Test
    fun `회차 읽기는 일정 번호와 시작 시각 순으로 정렬해 달라고 요청한다`() = runTest {
        reader.loadInstances(googleInfo, TimeRange(1_000, 2_000))

        assertThat(FakeCalendarProvider.lastInstanceSortOrder).isEqualTo("${Instances.EVENT_ID}, ${Instances.BEGIN}")
    }

    @Test
    fun `반복 회차는 자기 시작 시각을 원래 시작 시각으로 쓰고 식별값을 그대로 싣는다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 1, begin = 500, uid = "uid-1", rrule = "FREQ=DAILY", syncId = "sync-1")

        val result = readOne()

        assertThat(result.originalStartMillis).isEqualTo(500)
        assertThat(result.iCalUid).isEqualTo("uid-1")
        assertThat(result.syncId).isEqualTo("sync-1")
        assertThat(result.originalSyncId).isNull()
    }

    @Test
    fun `반복이 아닌 일정은 회차 원래 시작 시각이 0이다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 1, begin = 500, uid = "uid-1")

        assertThat(readOne().originalStartMillis).isEqualTo(ProviderInstance.ORIGINAL_START_OF_NON_RECURRING_EVENT)
        assertThat(readOne().originalEventId).isNull()
    }

    @Test
    fun `예외 회차는 원래 시작 시각과 원래 일정의 번호·식별값을 싣는다`() = runTest {
        FakeCalendarProvider.instances += instance(
            eventId = 11, begin = 700, originalId = "10", originalInstanceTime = 600, syncId = "g-10_20251106", originalSyncId = "g-10",
        )

        val result = readOne()

        assertThat(result.originalStartMillis).isEqualTo(600)
        assertThat(result.originalEventId).isEqualTo(10)
        assertThat(result.syncId).isEqualTo("g-10_20251106")
        assertThat(result.originalSyncId).isEqualTo("g-10")
        assertThat(result.rrule).isNull()
    }

    @Test
    fun `종일 일정은 기기 시간대와 상관없이 UTC 자정 밀리초를 그대로 돌려준다`() = runTest {
        val utcMidnight = 1_762_387_200_000L
        FakeCalendarProvider.instances += instance(eventId = 1, begin = utcMidnight, allDay = 1, timeZone = "UTC")
        val original = TimeZone.getDefault()
        try {
            listOf("Asia/Seoul", "Pacific/Honolulu").forEach { zone ->
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                val result = reader.loadInstances(googleInfo, TimeRange(0, Long.MAX_VALUE))!!.single()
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

        assertThat(reader.loadInstances(googleInfo, TimeRange(0, 100))).isNull()
    }

    @Test
    fun `제공자가 응답하지 않으면 빈 목록이 아니라 예외다`() = runTest {
        FakeCalendarProvider.returnNullInstances = true

        assertThrows(IllegalStateException::class.java) { runBlocking { reader.loadInstances(googleInfo, TimeRange(0, 100)) } }
    }

    @Test
    fun `일정이 없는 기간은 빈 목록이다`() = runTest {
        assertThat(reader.loadInstances(googleInfo, TimeRange(0, 100))).isEmpty()
    }

    @Test
    fun `기간 시작 시각에 끝난 회차는 빼고, 시작 시각의 길이 0인 회차는 남긴다`() = runTest {
        FakeCalendarProvider.instances += instance(eventId = 1, begin = 0, end = 100)
        FakeCalendarProvider.instances += instance(eventId = 2, begin = 100, end = 100)
        FakeCalendarProvider.instances += instance(eventId = 3, begin = 50, end = 150)

        val result = reader.loadInstances(googleInfo, TimeRange(100, 200))!!

        assertThat(result.map { it.eventId }).containsExactly(2L, 3L)
    }

    private suspend fun readOne(): ProviderInstance =
        reader.loadInstances(googleInfo, TimeRange(0, 1_000))!!.single()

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
        val table = when {
            uri.toString().startsWith(Instances.CONTENT_URI.toString()) -> {
                lastInstanceUri = uri
                lastInstanceSortOrder = sortOrder
                if (returnNullInstances) return null
                instances
            }
            uri == Calendars.CONTENT_URI -> calendars
            uri == Events.CONTENT_URI -> events
            else -> error("예상하지 않은 uri: $uri")
        }
        return cursor(requireNotNull(projection), table.filter { it.matches(selection, selectionArgs) })
    }

    /** 예외 회차만 만든다. */
    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        require(uri.toString().startsWith(Events.CONTENT_EXCEPTION_URI.toString())) { "예상하지 않은 uri: $uri" }
        val mod = requireNotNull(values).valueSet().associate { it.key to it.value }
        val master = events.single { it[Events._ID] == ContentUris.parseId(uri) }
        require(PROVIDER_EXCEPTION_COLUMNS.containsAll(mod.keys)) { "Exceptions can't overwrite ${mod.keys - PROVIDER_EXCEPTION_COLUMNS}" }
        if (master[Events.RRULE] == null) return null
        val row = exceptionRow(master, mod).apply { put(Events._ID, nextId++) }
        events += row
        // 실제 제공자처럼 그 시각의 원래 회차를 예외 회차로 바꿔 끼운다. 만든 뒤 고친 시각은 따라가지 않는다.
        val originalStart = row[Events.ORIGINAL_INSTANCE_TIME]
        instances.removeAll { it[Instances.EVENT_ID] == master[Events._ID] && it[Instances.BEGIN] == originalStart }
        if (row[Events.STATUS] != Events.STATUS_CANCELED) {
            instances += mapOf(
                Instances.CALENDAR_ID to row[Events.CALENDAR_ID],
                Instances.EVENT_ID to row[Events._ID],
                Instances.BEGIN to row[Events.DTSTART],
                Instances.END to row[Events.DTEND],
                Instances.TITLE to row[Events.TITLE],
                Instances.ORIGINAL_ID to row[Events.ORIGINAL_ID],
                Instances.ORIGINAL_INSTANCE_TIME to originalStart,
                Instances.STATUS to row[Events.STATUS],
            )
        }
        return ContentUris.withAppendedId(Events.CONTENT_URI, row[Events._ID] as Long)
    }

    /** 접근 계층처럼 번호 없는 URI와 조건으로만 쓴다. */
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
        val rows = selected(uri, selection, selectionArgs)
        rows.forEach { row -> requireNotNull(values).valueSet().forEach { row[it.key] = it.value } }
        return rows.size
    }

    /** 앱이 지우면 동기화 전까지 행이 지움 표시로 남고, 서버 식별값이 없는 예외 회차만 함께 지워진다. */
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        val rows = selected(uri, selection, selectionArgs)
        rows.forEach { row ->
            row[Events.DELETED] = 1
            events.filter { it[Events.ORIGINAL_ID] == row[Events._ID].toString() && it[Events._SYNC_ID] == null }
                .forEach { it[Events.DELETED] = 1 }
        }
        return rows.size
    }

    override fun getType(uri: Uri): String? = null

    /**
     * 제공자처럼 원래 일정의 값을 복사하고 넘긴 값을 덮어쓴다. 상태를 넘기지 않으면 미정이고,
     * 끝은 넘긴 값과 관계없이 시작에 원래 일정의 길이를 더한 값이다.
     */
    private fun exceptionRow(master: Map<String, Any?>, mod: Map<String, Any?>): MutableMap<String, Any?> {
        val row = (master - listOf(Events._ID, Events.RRULE, Events.RDATE, Events.EXRULE, Events.EXDATE)).toMutableMap()
        row.putAll(mod)
        row[Events.ORIGINAL_ID] = master[Events._ID].toString()
        row.putIfAbsent(Events.STATUS, Events.STATUS_TENTATIVE)
        if (!mod.containsKey(Events.DTSTART)) row[Events.DTSTART] = mod[Events.ORIGINAL_INSTANCE_TIME]
        val seconds = master[Events.DURATION].toString().removePrefix("P").removeSuffix("S").toLong()
        row[Events.DTEND] = row[Events.DTSTART].toString().toLong() + seconds * 1_000
        row.remove(Events.DURATION)
        return row
    }

    private fun selected(uri: Uri, selection: String?, args: Array<out String>?): List<MutableMap<String, Any?>> {
        require(uri == Events.CONTENT_URI && selection != null) { "예상하지 않은 쓰기: $uri $selection" }
        return events.filter { it.matches(selection, args) }
    }

    private fun cursor(projection: Array<out String>, rows: List<Map<String, Any?>>) =
        MatrixCursor(projection).apply {
            rows.forEach { row -> addRow(projection.map { row[it] }) }
        }

    /** 접근 계층이 쓰는 `열=?`·`열=숫자`·`열 IN (?,…)`을 AND로 이은 조건만 푼다. 지움 표시가 없는 행은 0이다. */
    private fun Map<String, Any?>.matches(selection: String?, args: Array<out String>?): Boolean {
        if (selection == null) return true
        val values = requireNotNull(args).iterator()
        return selection.split(" AND ").all { clause ->
            val (column, operand) = clause.split(Regex("\\s*(=| IN )\\s*"), limit = 2)
            val expected = operand.trim().toIntOrNull()?.let { listOf("$it") } ?: List(operand.count { it == '?' }) { values.next() }
            val name = column.trim()
            (this[name] ?: 0.takeIf { name == Events.DELETED })?.toString() in expected
        }
    }

    companion object {
        /** 제공자 `ALLOWED_IN_EXCEPTION`에서 이 테스트가 닿는 열이다. */
        val PROVIDER_EXCEPTION_COLUMNS = setOf(
            Events.TITLE, Events.EVENT_LOCATION, Events.DESCRIPTION, Events.STATUS, Events.DTSTART,
            Events.EVENT_TIMEZONE, Events.EVENT_END_TIMEZONE, Events.DURATION, Events.ALL_DAY, Events.AVAILABILITY,
            Events.RRULE, Events.RDATE, Events.EXRULE, Events.EXDATE, Events.ORIGINAL_INSTANCE_TIME, Events.UID_2445,
        )
        val calendars = mutableListOf<Map<String, Any?>>()
        val instances = mutableListOf<Map<String, Any?>>()
        val events = mutableListOf<MutableMap<String, Any?>>()
        var nextId = 1_000L
        var lastInstanceUri: Uri? = null
        var lastInstanceSortOrder: String? = null
        var returnNullInstances = false

        fun reset() {
            calendars.clear()
            instances.clear()
            events.clear()
            nextId = 1_000L
            lastInstanceUri = null
            lastInstanceSortOrder = null
            returnNullInstances = false
        }
    }
}
