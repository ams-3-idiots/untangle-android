package com.untangle.feature.timer.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.timer.domain.model.Subtask
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import com.untangle.core.analytics.event.api.AnalyticsHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.time.Instant

private const val ISO_MILLIS = """\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z"""

class TaskRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val repository = TaskRepositoryImpl(dao, analytics, crashReporter)

    @Test
    fun `제목과 하위 작업의 체크 여부를 옮긴다`() = runTest {
        stored(task("t1", "보고서 쓰기"), task("s1", "자료 모으기", status = "done"), task("s2", "초안"))

        val task = repository.getTask("t1")!!

        assertThat(task.title).isEqualTo("보고서 쓰기")
        assertThat(task.subtasks).containsExactly(
            Subtask(id = "s1", title = "자료 모으기", isDone = true, completedAt = null),
            Subtask(id = "s2", title = "초안", isDone = false, completedAt = null),
        ).inOrder()
    }

    @Test
    fun `할 일이 없으면 null이다`() = runTest {
        stored(parent = null)

        assertThat(repository.getTask("t1")).isNull()
        assertThat(repository.observeTask("t1").first()).isNull()
    }

    @Test
    fun `관찰도 같은 할 일을 준다`() = runTest {
        stored(task("t1", "보고서 쓰기"), task("s1", "자료 모으기"))

        assertThat(repository.observeTask("t1").first()?.subtasks).hasSize(1)
    }

    @Test
    fun `관찰 중 부모 행 쿼리가 실패해도 기록하고 다시 구독해 값을 낸다`() = runTest {
        val failure = IOException("disk")
        every { dao.observeSubtasks("t1") } returns flowOf(emptyList())
        coEvery { dao.getTask("t1") } throws failure andThen task("t1", "보고서 쓰기")

        val observed = repository.observeTask("t1").first()

        assertThat(observed?.title).isEqualTo("보고서 쓰기")
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `체크하면 done으로 쓰고 완료 시각을 함께 싣는다`() = runTest {
        stored(task("t1", "task"))
        val completedAt = slot<String>()
        coEvery { dao.updateStatusAndCompleteParent(any(), any(), capture(completedAt), any(), any()) } returns false

        repository.setStatus("t1", isDone = true)

        coVerify { dao.updateStatusAndCompleteParent(id = "t1", status = "done", completedAt = any(), updatedAt = any(), newEventId = any()) }
        assertThat(completedAt.captured).matches(ISO_MILLIS)
        verify(exactly = 1) { analytics.logEvent("task_status_changed", match { it["from"] == "active" && it["to"] == "done" && it["task_id"] == "t1" && it["is_sample"] == false }) }
    }

    @Test
    fun `샘플 여부를 옮기고 상태 변경 이벤트에도 싣는다`() = runTest {
        stored(task("t1", "task", isSample = true))
        coEvery { dao.updateStatusAndCompleteParent(any(), any(), any(), any(), any()) } returns false

        assertThat(repository.getTask("t1")!!.isSample).isTrue()
        repository.setStatus("t1", isDone = true)

        verify(exactly = 1) { analytics.logEvent("task_status_changed", match { it["is_sample"] == true }) }
    }

    @Test
    fun `해제하면 active로 쓰고 완료 시각을 비운다`() = runTest {
        stored(task("t1", "task", status = "done"))
        coEvery { dao.updateStatusAndCompleteParent(any(), any(), any(), any(), any()) } returns false

        repository.setStatus("t1", isDone = false)

        coVerify { dao.updateStatusAndCompleteParent(id = "t1", status = "active", completedAt = null, updatedAt = any(), newEventId = any()) }
    }

    @Test
    fun `완료 시각과 updated_at은 같은 스탬프다`() = runTest {
        stored(task("t1", "task"))
        val completedAt = slot<String>()
        val updatedAt = slot<String>()
        coEvery {
            dao.updateStatusAndCompleteParent(any(), any(), capture(completedAt), capture(updatedAt), any())
        } returns false

        repository.setStatus("t1", isDone = true)

        assertThat(updatedAt.captured).matches(ISO_MILLIS)
        assertThat(completedAt.captured).isEqualTo(updatedAt.captured)
    }

    @Test
    fun `하위 작업의 누적 집중 초를 옮긴다`() = runTest {
        stored(task("t1", "보고서 쓰기"), task("s1", "자료 모으기", status = "done", focusedSeconds = 720))

        assertThat(repository.getTask("t1")!!.subtasks.single().focusedSeconds).isEqualTo(720)
    }

    @Test
    fun `하위 작업의 완료 시각을 옮기고 형식이 깨진 값은 비운다`() = runTest {
        stored(
            task("t1", "보고서 쓰기"),
            task("s1", "자료 모으기", status = "done", completedAt = "2026-09-16T12:48:00.000Z"),
            task("s2", "초안", status = "done", completedAt = "어제"),
        )

        val subtasks = repository.getTask("t1")!!.subtasks

        assertThat(subtasks[0].completedAt).isEqualTo(Instant.parse("2026-09-16T12:48:00.000Z"))
        assertThat(subtasks[1].completedAt).isNull()
    }

    @Test
    fun `이미 완료된 작업의 중복 요청은 이벤트를 만들지 않는다`() = runTest {
        stored(task("t1", "task", status = "done"))
        repository.setStatus("t1", true)
        coVerify(exactly = 0) { dao.updateStatusAndCompleteParent(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `상태 저장 실패는 완료 이벤트를 만들지 않는다`() = runTest {
        stored(task("t1", "task"))
        coEvery { dao.updateStatusAndCompleteParent(any(), any(), any(), any(), any()) } throws IllegalStateException("failed")
        runCatching { repository.setStatus("t1", true) }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    private fun stored(parent: TaskEntity?, vararg subtasks: TaskEntity) {
        coEvery { dao.getTask("t1") } returns parent
        every { dao.observeSubtasks("t1") } returns flowOf(subtasks.toList())
    }

    private fun task(
        id: String,
        title: String,
        status: String = "active",
        focusedSeconds: Int = 0,
        completedAt: String? = null,
        isSample: Boolean = false,
    ) = TaskEntity(
        id = id,
        title = title,
        status = status,
        focusedSeconds = focusedSeconds,
        completedAt = completedAt,
        isSample = isSample,
        sortOrder = 1024,
        createdAt = "2026-09-16T09:00:00.000Z",
        updatedAt = "2026-09-16T09:00:00.000Z",
    )
}
