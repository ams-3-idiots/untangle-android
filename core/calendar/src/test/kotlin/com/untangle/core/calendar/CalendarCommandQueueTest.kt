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
import com.untangle.core.calendar.model.CalendarCommand
import com.untangle.core.calendar.model.CalendarInfo
import com.untangle.core.calendar.model.ChangedEvent
import com.untangle.core.calendar.model.DeleteScope
import com.untangle.core.calendar.model.EventKey
import com.untangle.core.calendar.model.ProviderInstance.Companion.ORIGINAL_START_OF_NON_RECURRING_EVENT as NOT_RECURRING
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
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
class CalendarCommandQueueTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val writer = CalendarProviderWriter(app, CalendarProviderReader(app))
    private val info = CalendarInfo("me@gmail.com", "com.google", "me@gmail.com", 1L)
    private val key = EventKey(1, NOT_RECURRING, null)

    @Before
    fun setUp() {
        FakeCalendarProvider.reset()
        Robolectric.setupContentProvider(FakeCalendarProvider::class.java, CalendarContract.AUTHORITY)
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        FakeCalendarProvider.calendars += mapOf(
            Calendars._ID to 1L,
            Calendars.ACCOUNT_NAME to info.accountName,
            Calendars.ACCOUNT_TYPE to info.accountType,
            Calendars.CAL_SYNC1 to "me@gmail.com",
            Calendars.CALENDAR_ACCESS_LEVEL to Calendars.CAL_ACCESS_OWNER,
        )
        ContentResolver.setMasterSyncAutomatically(true)
        setSync(true)
        FakeCalendarProvider.events += mutableMapOf(
            Events._ID to 1L,
            Events.CALENDAR_ID to 1L,
            Events.DTSTART to 100L,
            Events.DTEND to 110L,
            Events.EVENT_TIMEZONE to "Asia/Seoul",
            Events.TITLE to "제목",
        )
        FakeCalendarProvider.instances += mapOf(
            Instances.CALENDAR_ID to 1L,
            Instances.EVENT_ID to 1L,
            Instances.BEGIN to 100L,
            Instances.END to 110L,
            Instances.TITLE to "제목",
        )
    }

    @Test
    fun `고치기는 실행 취소 시간이 지나야 쓰이고 pending이 비워진다`() = runTest {
        val queue = queue()
        queue.submit(rename("새 제목"))

        advanceTimeBy(WINDOW_MS - 1)
        assertThat(title()).isEqualTo("제목")
        assertThat(queue.pending.value).isNotNull()

        advanceTimeBy(2)
        queue.pending.first { it == null }
        assertThat(title()).isEqualTo("새 제목")
    }

    @Test
    fun `시간 안에 실행 취소하면 아무것도 쓰지 않는다`() = runTest {
        val queue = queue()
        val id = queue.submit(rename("새 제목"))

        queue.undo(id)
        advanceTimeBy(WINDOW_MS * 2)

        assertThat(title()).isEqualTo("제목")
        assertThat(queue.pending.value).isNull()
    }

    @Test
    fun `다음 명령을 넣으면 앞 명령을 곧바로 쓰고 그 실행 취소는 아무것도 하지 않는다`() = runTest {
        val queue = queue()
        val first = queue.submit(rename("A"))

        val second = queue.submit(rename("B"))
        assertThat(title()).isEqualTo("A")
        queue.undo(first)

        assertThat(title()).isEqualTo("A")
        assertThat(queue.pending.value?.id).isEqualTo(second)
    }

    @Test
    fun `commit하면 시간을 기다리지 않고 쓴다`() = runTest {
        val queue = queue()
        val id = queue.submit(rename("새 제목"))

        queue.commit(id)

        assertThat(title()).isEqualTo("새 제목")
        assertThat(queue.pending.value).isNull()
    }

    @Test
    fun `회차가 없으면 넣지 않고 던진다`() = runTest {
        val queue = queue()

        val error = runCatching { queue.submit(CalendarCommand.Update(info, ChangedEvent(EventKey(99, NOT_RECURRING, null), title = "x"))) }

        assertThat(error.exceptionOrNull()).isInstanceOf(CalendarEventNotFoundException::class.java)
        assertThat(queue.pending.value).isNull()
    }

    @Test
    fun `동기화가 꺼져 있으면 넣지 않고 던진다`() = runTest {
        val queue = queue()
        setSync(false)

        val error = runCatching { queue.submit(rename("새 제목")) }

        assertThat(error.exceptionOrNull()).isInstanceOf(CalendarSyncDisabledException::class.java)
        assertThat(queue.pending.value).isNull()
    }

    @Test
    fun `넣은 뒤 다른 앱이 일정을 지우면 failures로 그 명령이 오고 pending이 비워진다`() = runTest {
        val queue = queue()
        val failure = async { queue.failures.first() }
        runCurrent()
        val id = queue.submit(rename("새 제목"))
        FakeCalendarProvider.events.single { it[Events._ID] == 1L }[Events.DELETED] = 1

        queue.commit(id)

        assertThat(failure.await().pending.id).isEqualTo(id)
        assertThat(failure.await().cause).isInstanceOf(CalendarEventNotFoundException::class.java)
        assertThat(queue.pending.value).isNull()
    }

    @Test
    fun `commitAllNow는 기다리던 명령을 곧바로 쓴다`() = runTest {
        val queue = queue()
        queue.submit(CalendarCommand.Delete(info, key, DeleteScope.OCCURRENCE))

        queue.commitAllNow()

        assertThat(FakeCalendarProvider.events.single { it[Events._ID] == 1L }[Events.DELETED]).isEqualTo(1)
        assertThat(queue.pending.value).isNull()
    }

    @Test
    fun `넣은 쪽의 범위가 끝나도 시간이 지나면 쓴다`() = runTest {
        val queue = queue()
        val screen = Job()
        launch(screen) { queue.submit(rename("새 제목")) }
        queue.pending.first { it != null }

        screen.cancel()
        advanceTimeBy(WINDOW_MS + 1)
        queue.pending.first { it == null }

        assertThat(title()).isEqualTo("새 제목")
    }

    @Test
    fun `동시에 넣은 명령은 넣은 순서대로 쓴다`() = runTest {
        val queue = queue()

        listOf("A", "B", "C").map { async { queue.submit(rename(it)) } }.awaitAll()
        assertThat(title()).isEqualTo("B")

        queue.commitAllNow()
        assertThat(title()).isEqualTo("C")
    }

    @Test
    fun `같은 반복 회차를 연달아 고치면 뒤 명령은 앞 명령이 만든 예외 회차를 고친다`() = runTest {
        FakeCalendarProvider.events += mutableMapOf(
            Events._ID to 10L,
            Events.CALENDAR_ID to 1L,
            Events.DTSTART to 100L,
            Events.DURATION to "P10S",
            Events.EVENT_TIMEZONE to "Asia/Seoul",
            Events.TITLE to "반복",
            Events.RRULE to "FREQ=DAILY",
            Events.STATUS to Events.STATUS_CONFIRMED,
        )
        listOf(100L, 600L).forEach {
            FakeCalendarProvider.instances += mapOf(
                Instances.CALENDAR_ID to 1L,
                Instances.EVENT_ID to 10L,
                Instances.BEGIN to it,
                Instances.END to it + 10,
                Instances.TITLE to "반복",
                Instances.RRULE to "FREQ=DAILY",
                Instances.STATUS to Events.STATUS_CONFIRMED,
            )
        }
        val occurrence = EventKey(10, 600, null)
        val queue = queue()

        queue.submit(CalendarCommand.Update(info, ChangedEvent(occurrence, title = "A")))
        queue.submit(CalendarCommand.Update(info, ChangedEvent(occurrence, title = "B")))
        val exception = FakeCalendarProvider.events.single { it[Events.ORIGINAL_ID] == "10" }
        assertThat(queue.pending.value?.command?.key).isEqualTo(EventKey(exception[Events._ID] as Long, 600, 10))

        queue.commitAllNow()

        assertThat(exception[Events.TITLE]).isEqualTo("B")
        assertThat(FakeCalendarProvider.events.count { it[Events.ORIGINAL_ID] == "10" }).isEqualTo(1)
    }

    private fun TestScope.queue() = CalendarCommandQueue(writer, backgroundScope, WINDOW_MS)

    private fun rename(title: String) = CalendarCommand.Update(info, ChangedEvent(key, title = title))

    private fun title() = FakeCalendarProvider.events.single { it[Events._ID] == 1L }[Events.TITLE]

    private fun setSync(enabled: Boolean) =
        ContentResolver.setSyncAutomatically(Account(info.accountName, info.accountType), CalendarContract.AUTHORITY, enabled)

    private companion object {
        const val WINDOW_MS = 5_000L
    }
}
