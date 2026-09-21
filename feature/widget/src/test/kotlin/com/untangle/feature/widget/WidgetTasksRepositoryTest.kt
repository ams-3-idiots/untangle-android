package com.untangle.feature.widget

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.WidgetTaskRow
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WidgetTasksRepositoryTest {

    private val taskDao = mockk<TaskDao>()

    @Test
    fun load_readsYesterday_beforeTheLogicalDayBoundary() = runTest {
        val day = slot<String>()
        stubRows(day)

        repositoryAt("2026-06-02T03:59:00").load(limit = 5)

        assertThat(day.captured).isEqualTo("2026-06-01")
    }

    @Test
    fun load_readsToday_fromTheLogicalDayBoundary() = runTest {
        val day = slot<String>()
        stubRows(day)

        repositoryAt("2026-06-02T04:00:00").load(limit = 5)

        assertThat(day.captured).isEqualTo("2026-06-02")
    }

    @Test
    fun load_reportsTheFullCount_notTheTruncatedListLength() = runTest {
        every { taskDao.observeWidgetTasks(any(), any()) } returns flowOf(
            listOf(row(id = "a", remainingCount = 9), row(id = "b", remainingCount = 9)),
        )

        val tasks = repositoryAt("2026-06-02T09:00:00").load(limit = 2)

        assertThat(tasks.rows.map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(tasks.remainingCount).isEqualTo(9)
    }

    @Test
    fun load_reportsZero_whenNoRowMatches() = runTest {
        every { taskDao.observeWidgetTasks(any(), any()) } returns flowOf(emptyList())

        val tasks = repositoryAt("2026-06-02T09:00:00").load(limit = 5)

        assertThat(tasks.rows).isEmpty()
        assertThat(tasks.remainingCount).isEqualTo(0)
    }

    @Test
    fun load_keepsTheRowWhoseReminderIsUnparseable() = runTest {
        every { taskDao.observeWidgetTasks(any(), any()) } returns flowOf(
            listOf(
                row(id = "broken", remindAt = "not-a-timestamp"),
                row(id = "ok", remindAt = "2026-06-02T00:30:00.000Z"),
            ),
        )

        val tasks = repositoryAt("2026-06-02T09:00:00").load(limit = 5)

        assertThat(tasks.rows.map { it.id }).containsExactly("broken", "ok").inOrder()
        assertThat(tasks.rows.first().remindAt).isNull()
        assertThat(tasks.rows.last().remindAt).isEqualTo(Instant.parse("2026-06-02T00:30:00.000Z"))
    }

    private fun stubRows(day: io.mockk.CapturingSlot<String>) {
        every { taskDao.observeWidgetTasks(capture(day), any()) } returns flowOf(emptyList())
    }

    private fun repositoryAt(localDateTime: String) = WidgetTasksRepository(
        taskDao = taskDao,
        clock = Clock.fixed(Instant.parse("${localDateTime}Z"), ZoneId.of("UTC")),
    )

    private fun row(
        id: String,
        remindAt: String? = null,
        remainingCount: Int = 1,
    ) = WidgetTaskRow(id = id, title = "task-$id", remindAt = remindAt, remainingCount = remainingCount)
}
