package com.untangle.feature.timer.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.timer.domain.model.TimerSubtask
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TimerTaskRepositoryTest {

    private val dao: TaskDao = mockk()
    private val repository = TimerTaskRepository(dao)

    @Test
    fun `제목과 하위 작업의 체크 여부를 옮긴다`() = runTest {
        stored(task("t1", "보고서 쓰기"), task("s1", "자료 모으기", status = "done"), task("s2", "초안"))

        val task = repository.getTask("t1")!!

        assertThat(task.title).isEqualTo("보고서 쓰기")
        assertThat(task.subtasks).containsExactly(
            TimerSubtask(id = "s1", title = "자료 모으기", isDone = true),
            TimerSubtask(id = "s2", title = "초안", isDone = false),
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
    fun `체크하면 done으로 쓴다`() = runTest {
        coEvery { dao.setStatus(any(), any(), any()) } returns Unit

        repository.setStatus("t1", isDone = true)

        coVerify { dao.setStatus(id = "t1", status = "done", updatedAt = any()) }
    }

    @Test
    fun `해제하면 active로 쓴다`() = runTest {
        coEvery { dao.setStatus(any(), any(), any()) } returns Unit

        repository.setStatus("t1", isDone = false)

        coVerify { dao.setStatus(id = "t1", status = "active", updatedAt = any()) }
    }

    @Test
    fun `updated_at은 tasks 시각 컬럼 포맷이다`() = runTest {
        val updatedAt = slot<String>()
        coEvery { dao.setStatus(any(), any(), capture(updatedAt)) } returns Unit

        repository.setStatus("t1", isDone = true)

        assertThat(updatedAt.captured).matches("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z""")
    }

    private fun stored(parent: TaskEntity?, vararg subtasks: TaskEntity) {
        coEvery { dao.getTask("t1") } returns parent
        every { dao.observeSubtasks("t1") } returns flowOf(subtasks.toList())
    }

    private fun task(id: String, title: String, status: String = "active") = TaskEntity(
        id = id,
        title = title,
        status = status,
        sortOrder = 1024,
        createdAt = "2026-09-16T09:00:00.000Z",
        updatedAt = "2026-09-16T09:00:00.000Z",
    )
}
