package com.untangle.feature.todo

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.TaskStatus
import org.junit.Test
import java.time.Instant

class TodoAnalyticsTest {
    private val analytics = RecordingAnalyticsHelper()

    @Test
    fun `편집 필드는 고정 순서이며 모든 변경도 100자 안에 들어간다`() {
        val origin = todo(
            id = "parent",
            title = "원래 제목",
            memo = "원래 메모",
            estimatedMinutes = 30,
            subtasks = listOf(
                subtask(id = "kept", parentId = "parent", title = "원래 단계"),
                subtask(id = "deleted", parentId = "parent"),
            ),
        )
        val saved = origin.copy(
            title = "새 제목",
            memo = "새 메모",
            estimatedMinutes = 15,
            status = TaskStatus.DONE,
            remindAt = Instant.parse("2026-09-23T12:00:00Z"),
            subtasks = listOf(
                origin.subtasks.first().copy(title = "바뀐 단계", isDone = true),
                subtask(id = "new", parentId = "parent", title = "새 단계"),
            ),
        )

        analytics.logTaskEdited(origin, saved, elapsedMs = 1234L)

        val params = analytics.single("task_edited")
        val fields = "title,memo,estimate,status,remind_at,subtask_title,subtask_deleted,subtask_added,subtask_status"
        assertThat(params).containsExactly(
            "task_id", "parent",
            "is_sample", false,
            "fields", fields,
            "is_split", true,
            "memo_length", "새 메모".length,
            "elapsed_ms", 1234L,
        )
        assertThat(fields.length).isAtMost(100)
        assertThat(params.values).containsNoneOf("새 제목", "새 메모", "바뀐 단계", "새 단계")
    }

    @Test
    fun `정규화 뒤 변경 없는 저장은 편집 이벤트가 없다`() {
        val origin = todo(memo = null)

        analytics.logTaskEdited(origin, origin.copy(memo = "  "), elapsedMs = 1234L)

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `마지막 하위작업 삭제도 기존에 쪼갠 할 일의 편집으로 남는다`() {
        val origin = todo(subtasks = listOf(subtask()))

        analytics.logTaskEdited(origin, origin.copy(subtasks = emptyList()), elapsedMs = 100L)

        assertThat(analytics.single("task_edited")["fields"]).isEqualTo("subtask_deleted")
        assertThat(analytics.single("task_edited")["is_split"]).isEqualTo(true)
    }

    @Test
    fun `하위작업 표시 순서만 바뀌면 편집으로 세지 않는다`() {
        val origin = todo(subtasks = listOf(subtask(id = "a"), subtask(id = "b")))

        analytics.logTaskEdited(origin, origin.copy(subtasks = origin.subtasks.reversed()), elapsedMs = 100L)

        assertThat(analytics.events).isEmpty()
    }
}
