package com.untangle.feature.notification

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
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
        TaskReminders(dao, alarms, backgroundScope).start()
        runCurrent()

        emissions.emit(listOf(task()))
        runCurrent()

        assertThat(alarms.calls).containsExactly("schedule:t1")
    }

    private fun TestScope.reminders() = TaskReminders(dao, alarms, backgroundScope)

    private fun remindable(vararg rows: TaskEntity) {
        every { dao.observeRemindable() } returns flowOf(rows.toList())
    }

    private fun task(
        id: String = "t1",
        status: String = "active",
        parentId: String? = null,
        deletedAt: String? = null,
        remindAt: String? = future,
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
    )
}
