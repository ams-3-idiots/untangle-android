package com.untangle.feature.notification

import com.google.common.truth.Truth.assertThat
import com.untangle.core.cache.StoreResetException
import org.junit.Assert.assertThrows
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import io.mockk.every
import io.mockk.verify
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.time.Instant

/**
 * 대역은 시스템 알람표의 두 성질을 흉내 낸다 — 같은 할 일에 두 번 걸면 **덮어쓴다**(`PendingIntent`
 * 동일성), 그리고 호출 하나하나가 [calls]에 남는다.
 */
private class RecordingAlarms : TaskAlarmScheduler {
    val calls = mutableListOf<String>()
    val scheduled = mutableMapOf<String, Long>()

    override fun schedule(taskId: String, atMillis: Long) {
        calls += "schedule:$taskId"
        scheduled[taskId] = atMillis
    }

    override fun cancel(taskId: String) {
        calls += "cancel:$taskId"
        scheduled -= taskId
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TaskRemindersTest {

    private val dao: TaskDao = mockk()
    private val alarms = RecordingAlarms()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val toggle = MutableStateFlow(true)
    private val settings: SettingsPreferencesDataSource = mockk {
        every { reminderEnabled } returns toggle
    }

    private val future = Instant.now().plusSeconds(3600).toUtcIsoMillis()
    private val past = Instant.now().minusSeconds(3600).toUtcIsoMillis()

    @Test
    fun `활성이고 미래인 행은 그 시각에 예약된다`() = runTest {
        remindable(task())

        reminders().resync()

        assertThat(alarms.scheduled).containsExactly("t1", Instant.parse(future).toEpochMilli())
    }

    @Test
    fun `완료된 행은 예약 대상이 아니라 취소된다`() = runTest {
        remindable(task(status = "done"))

        reminders().resync()

        assertThat(alarms.calls).containsExactly("cancel:t1")
        assertThat(alarms.scheduled).isEmpty()
    }

    @Test
    fun `보관된 행은 예약 대상이 아니라 취소된다`() = runTest {
        remindable(task(status = "archived"))

        reminders().resync()

        assertThat(alarms.calls).containsExactly("cancel:t1")
    }

    @Test
    fun `삭제된 행은 예약 대상이 아니라 취소된다`() = runTest {
        remindable(task(deletedAt = past))

        reminders().resync()

        assertThat(alarms.calls).containsExactly("cancel:t1")
    }

    @Test
    fun `시각이 없는 행은 예약 대상이 아니라 취소된다`() = runTest {
        remindable(task(remindAt = null))

        reminders().resync()

        assertThat(alarms.calls).containsExactly("cancel:t1")
    }

    @Test
    fun `지난 시각인 행은 예약 대상이 아니다`() = runTest {
        remindable(task(remindAt = past))

        reminders().resync()

        assertThat(alarms.calls).containsExactly("cancel:t1")
    }

    @Test
    fun `하위 할 일은 예약 대상이 아니다`() = runTest {
        remindable(task(parentId = "parent"))

        reminders().resync()

        assertThat(alarms.calls).containsExactly("cancel:t1")
    }

    @Test
    fun `같은 할 일을 두 번 재동기화해도 예약은 하나다`() = runTest {
        remindable(task())
        val reminders = reminders()

        reminders.resync()
        reminders.resync()

        assertThat(alarms.scheduled).hasSize(1)
    }

    @Test
    fun `테이블 변경 방출 하나에 재동기화가 한 번 돈다`() = runTest {
        val emissions = MutableSharedFlow<List<TaskEntity>>()
        every { dao.observeRemindable() } returns emissions
        TaskReminders(dao, settings, alarms, backgroundScope, analytics, crashReporter).start()
        runCurrent()

        emissions.emit(listOf(task()))
        runCurrent()

        assertThat(alarms.calls).containsExactly("schedule:t1")
    }

    @Test
    fun `관찰이 쿼리 실패로 끊겨도 기록하고 백오프 뒤 다시 구독해 예약한다`() = runTest {
        val failure = IOException("disk")
        var calls = 0
        every { dao.observeRemindable() } returns flow {
            if (calls++ == 0) throw failure
            emit(listOf(task()))
        }
        reminders().start()

        runCurrent()
        verify(exactly = 1) { crashReporter.recordException(failure) }
        assertThat(alarms.calls).isEmpty()

        advanceTimeBy(500)
        runCurrent()

        assertThat(alarms.calls).containsExactly("schedule:t1")
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `리마인더 토글이 꺼져 있으면 예약 대상이 없고 기존 예약이 취소된다`() = runTest {
        remindable(task())
        toggle.value = false

        reminders().resync()

        assertThat(alarms.calls).containsExactly("cancel:t1")
        assertThat(alarms.scheduled).isEmpty()
    }

    /** `remind_at` 은 지우지 않으므로 다시 켜면 정해 둔 시각이 그대로 살아나야 한다. */
    @Test
    fun `토글을 다시 켜면 저장된 시각이 그대로 예약된다`() = runTest {
        remindable(task())
        val reminders = reminders()
        toggle.value = false
        reminders.resync()

        toggle.value = true
        reminders.resync()

        assertThat(alarms.scheduled).containsExactly("t1", Instant.parse(future).toEpochMilli())
    }

    @Test
    fun `토글 값 변경 하나에 재동기화가 한 번 돈다`() = runTest {
        remindable(task())
        TaskReminders(dao, settings, alarms, backgroundScope, analytics, crashReporter).start()
        runCurrent()

        toggle.value = false
        runCurrent()

        assertThat(alarms.calls).containsExactly("schedule:t1", "cancel:t1").inOrder()
    }

    @Test
    fun `같은 프로세스에서 재동기화해도 예약 이벤트를 중복 기록하지 않는다`() = runTest {
        remindable(task())
        val reminders = reminders()
        reminders.resync()
        reminders.resync()
        verify(exactly = 1) { analytics.logEvent("reminder_scheduled", any()) }
    }

    @Test
    fun `예약 이벤트는 행의 is_sample 을 싣는다`() = runTest {
        val reminders = reminders()
        remindable(task(isSample = true))
        reminders.resync()
        remindable(task(isSample = true, status = "done"))
        reminders.resync()
        verify(exactly = 1) { analytics.logEvent("reminder_scheduled", match { it["is_sample"] == true }) }
        verify(exactly = 1) { analytics.logEvent("reminder_schedule_cancelled", match { it["is_sample"] == true }) }
    }

    @Test
    fun `행이 목록에서 사라진 취소도 예약 시점의 is_sample 을 싣는다`() = runTest {
        val reminders = reminders()
        remindable(task(isSample = true))
        reminders.resync()
        remindable()
        reminders.resync()
        verify(exactly = 1) { analytics.logEvent("reminder_schedule_cancelled", match { it["is_sample"] == true }) }
    }

    @Test
    fun `일반 행의 예약 이벤트는 is_sample false 를 싣는다`() = runTest {
        remindable(task())
        reminders().resync()
        verify(exactly = 1) { analytics.logEvent("reminder_scheduled", match { it["is_sample"] == false }) }
    }

    @Test
    fun `시각 변경은 이전 예약 취소와 새 예약을 연결한다`() = runTest {
        val reminders = reminders()
        remindable(task())
        reminders.resync()
        val later = Instant.parse(future).plusSeconds(3600).toUtcIsoMillis()
        remindable(task(remindAt = later))
        reminders.resync()
        verify(exactly = 1) { analytics.logEvent("reminder_schedule_cancelled", match {
            it["reservation_id"] == reminderReservationId("t1", future)
        }) }
        verify(exactly = 1) { analytics.logEvent("reminder_scheduled", match {
            it["reservation_id"] == reminderReservationId("t1", later)
        }) }
    }

    @Test
    fun `행이 사라지면 남아 있던 시스템 예약도 취소한다`() = runTest {
        val reminders = reminders()
        remindable(task())
        reminders.resync()
        remindable()
        reminders.resync()
        assertThat(alarms.scheduled).isEmpty()
        verify(exactly = 1) { analytics.logEvent("reminder_schedule_cancelled", any()) }
    }

    @Test
    fun `저장소 초기화 실패는 기록하고 알람 변경 없이 비동기 재동기화를 끝낸다`() = runTest {
        val failure = StoreResetException(IOException("reset failed"))
        every { dao.observeRemindable() } returns flow { throw failure }
        val onDone = mockk<() -> Unit>(relaxed = true)

        reminders().resyncAsync(onDone)
        runCurrent()

        verify(exactly = 1) { crashReporter.recordException(failure) }
        verify(exactly = 1) { onDone() }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
        assertThat(alarms.calls).isEmpty()
    }

    @Test
    fun `일반 IO 실패는 완료 콜백 뒤 기록 없이 전파한다`() {
        val failure = IOException("disk")
        every { dao.observeRemindable() } returns flow { throw failure }
        val onDone = mockk<() -> Unit>(relaxed = true)

        val thrown = assertThrows(IOException::class.java) {
            runTest {
                TaskReminders(dao, settings, alarms, this, analytics, crashReporter).resyncAsync(onDone)
                runCurrent()
            }
        }

        assertThat(thrown).isSameInstanceAs(failure)
        verify(exactly = 1) { onDone() }
        verify(exactly = 0) { crashReporter.recordException(any()) }
        assertThat(alarms.calls).isEmpty()
    }

    private fun TestScope.reminders() = TaskReminders(dao, settings, alarms, backgroundScope, analytics, crashReporter)

    private fun remindable(vararg rows: TaskEntity) {
        every { dao.observeRemindable() } returns flowOf(rows.toList())
    }

    private fun task(
        id: String = "t1",
        status: String = "active",
        parentId: String? = null,
        deletedAt: String? = null,
        remindAt: String? = future,
        isSample: Boolean = false,
    ) = TaskEntity(
        id = id,
        title = "할 일",
        status = status,
        parentId = parentId,
        sortOrder = 1024,
        createdAt = past,
        updatedAt = past,
        deletedAt = deletedAt,
        remindAt = remindAt,
        isSample = isSample,
    )
}
