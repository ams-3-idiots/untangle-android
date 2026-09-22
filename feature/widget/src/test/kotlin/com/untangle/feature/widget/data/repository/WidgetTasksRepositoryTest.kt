package com.untangle.feature.widget.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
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
        every { taskDao.observeActiveParents(capture(day)) } returns flowOf(emptyList())

        repositoryAt("2026-06-02T03:59:00").load()

        assertThat(day.captured).isEqualTo("2026-06-01")
    }

    @Test
    fun load_readsToday_fromTheLogicalDayBoundary() = runTest {
        val day = slot<String>()
        every { taskDao.observeActiveParents(capture(day)) } returns flowOf(emptyList())

        repositoryAt("2026-06-02T04:00:00").load()

        assertThat(day.captured).isEqualTo("2026-06-02")
    }

    @Test
    fun load_countsEveryMatchingRow_notJustTheOnesAWidgetCanDraw() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf((1..17).map { row(id = "t$it") })

        val tasks = repositoryAt("2026-06-02T09:00:00").load()

        // 헤더 숫자는 화면이 그리는 줄 수와 무관하게 조건을 만족하는 행의 전체 개수다.
        assertThat(tasks.remainingCount).isEqualTo(17)
        assertThat(tasks.rows).hasSize(17)
    }

    @Test
    fun load_reportsZero_whenNoRowMatches() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(emptyList())

        val tasks = repositoryAt("2026-06-02T09:00:00").load()

        assertThat(tasks.rows).isEmpty()
        assertThat(tasks.remainingCount).isEqualTo(0)
    }

    @Test
    fun load_keepsTheRowWhoseReminderIsUnparseable() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(
                row(id = "broken", remindAt = "not-a-timestamp"),
                row(id = "ok", remindAt = "2026-06-02T00:30:00.000Z"),
            ),
        )

        val tasks = repositoryAt("2026-06-02T09:00:00").load()

        assertThat(tasks.rows.map { it.id }).containsExactly("broken", "ok").inOrder()
        assertThat(tasks.rows.first().remindAt).isNull()
        assertThat(tasks.rows.last().remindAt).isEqualTo(Instant.parse("2026-06-02T00:30:00.000Z"))
    }

    private fun repositoryAt(localDateTime: String) = WidgetTasksRepository(
        taskDao = taskDao,
        clock = Clock.fixed(Instant.parse("${localDateTime}Z"), ZoneId.of("UTC")),
    )

    private fun row(id: String, remindAt: String? = null) = TaskEntity(
        id = id,
        title = "task-$id",
        plannedFor = "2026-06-02",
        sortOrder = 1024,
        createdAt = "2026-06-02T00:00:00.000Z",
        updatedAt = "2026-06-02T00:00:00.000Z",
        remindAt = remindAt,
    )
}

