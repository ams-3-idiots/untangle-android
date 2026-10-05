package com.untangle.feature.plan.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.model.TaskEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Test

class PlanTaskMapperTest {

    @Test
    fun `하위 예상 시간 합은 비어 있는 하위를 0으로 세고 상위의 예상 시간과 따로 담는다`() {
        val tasks = listOf(
            task("p", estimatedMinutes = 25),
            task("s1", parentId = "p", estimatedMinutes = 10),
            task("s2", parentId = "p", estimatedMinutes = 20),
            task("s3", parentId = "p"),
            task("alone"),
        ).toPlanTasks()

        assertThat(tasks.associate { it.id to it.subtaskMinutesSum }).containsExactly("p", 30, "alone", 0)
        assertThat(tasks.first().estimatedMinutes).isEqualTo(25)
    }

    @Test
    fun `하위 수는 전체이고 완료 수는 done인 하위만 센다`() {
        val tasks = listOf(
            task("p"),
            task("s1", parentId = "p", status = "done"),
            task("s2", parentId = "p"),
            task("s3", parentId = "p", status = "done"),
        ).toPlanTasks()

        assertThat(tasks.single().subtaskCount).isEqualTo(3)
        assertThat(tasks.single().completedSubtaskCount).isEqualTo(2)
    }

    @Test
    fun `하위가 없으면 둘 다 0이고 완료 상태는 상위 행에서 읽는다`() {
        val tasks = listOf(task("a", status = "done"), task("b")).toPlanTasks()

        assertThat(tasks.map { it.subtaskCount to it.completedSubtaskCount }).containsExactly(0 to 0, 0 to 0)
        assertThat(tasks.map { it.isDone }).containsExactly(true, false).inOrder()
    }

    @Test
    fun `시작 시각은 planned_time을 읽고 없거나 깨지면 null로 두되 행은 남긴다`() {
        val tasks = listOf(
            task("ok", plannedTime = "09:30"),
            task("none"),
            task("broken", plannedTime = "아침"),
            task("due", dueTime = "09:30"),
        ).toPlanTasks()

        assertThat(tasks.map { it.id }).containsExactly("ok", "none", "broken", "due").inOrder()
        assertThat(tasks.map { it.startTime }).containsExactly(LocalTime.of(9, 30), null, null, null).inOrder()
    }

    @Test
    fun `원본 값은 그대로 옮기고 입력 순서를 지킨다`() {
        val tasks = listOf(
            task("b", title = "둘째", plannedFor = "2026-10-04", estimatedMinutes = null, isSample = true, createdAt = "2026-10-01T00:00:02.000Z"),
            task("a", title = "첫째", plannedFor = "2026-10-05", estimatedMinutes = 25, createdAt = "2026-10-01T00:00:01.000Z"),
        ).toPlanTasks()

        assertThat(tasks.map { it.id }).containsExactly("b", "a").inOrder()
        val first = tasks[0]
        assertThat(first.title).isEqualTo("둘째")
        assertThat(first.plannedFor).isEqualTo(LocalDate.of(2026, 10, 4))
        assertThat(first.estimatedMinutes).isNull()
        assertThat(first.isSample).isTrue()
        assertThat(first.createdAt).isEqualTo("2026-10-01T00:00:02.000Z")
        assertThat(tasks[1].estimatedMinutes).isEqualTo(25)
        assertThat(tasks[1].isSample).isFalse()
    }

    @Test
    fun `planned_for가 없거나 깨진 상위 행은 건너뛰고 나머지는 남긴다`() {
        val tasks = listOf(
            task("broken", plannedFor = "내일"),
            task("sOfBroken", parentId = "broken"),
            task("missing", plannedFor = null),
            task("ok"),
            task("sOfOk", parentId = "ok"),
        ).toPlanTasks()

        assertThat(tasks.map { it.id }).containsExactly("ok")
        assertThat(tasks.single().subtaskCount).isEqualTo(1)
    }

    @Test
    fun `상세는 planned_for가 없거나 깨진 행에서 null이다`() {
        assertThat(task("missing", plannedFor = null).toPlanTaskDetail(emptyList())).isNull()
        assertThat(task("broken", plannedFor = "내일").toPlanTaskDetail(emptyList())).isNull()
    }

    @Test
    fun `상세는 하위 행과 보관된 행과 알 수 없는 상태에서 null이다`() {
        assertThat(task("child", parentId = "p").toPlanTaskDetail(emptyList())).isNull()
        assertThat(task("archived", status = "archived").toPlanTaskDetail(emptyList())).isNull()
        assertThat(task("odd", status = "paused").toPlanTaskDetail(emptyList())).isNull()
        assertThat(task("done", status = "done").toPlanTaskDetail(emptyList())).isNotNull()
    }

    @Test
    fun `상세는 원본 값을 옮기고 깨진 시각은 null로 둔다`() {
        val detail = task(
            "a",
            memo = "메모",
            estimatedMinutes = 25,
            plannedFor = "2026-10-04",
            status = "done",
            isSample = true,
            remindAt = "2026-10-05T04:00:00.000Z",
            focusedSeconds = 90,
        ).toPlanTaskDetail(
            listOf(
                task("s1", parentId = "a", status = "done", estimatedMinutes = 10, focusedSeconds = 30, completedAt = "2026-10-05T02:00:00.000Z"),
                task("s2", parentId = "a", completedAt = "어제"),
            ),
        )!!

        assertThat(detail.memo).isEqualTo("메모")
        assertThat(detail.estimatedMinutes).isEqualTo(25)
        assertThat(detail.plannedFor).isEqualTo(LocalDate.of(2026, 10, 4))
        assertThat(detail.isDone).isTrue()
        assertThat(detail.isSample).isTrue()
        assertThat(detail.remindAt).isEqualTo(Instant.parse("2026-10-05T04:00:00Z"))
        assertThat(detail.focusedSeconds).isEqualTo(90)
        assertThat(detail.subtasks.map { it.id }).containsExactly("s1", "s2").inOrder()
        assertThat(detail.subtasks[0].isDone).isTrue()
        assertThat(detail.subtasks[0].estimatedMinutes).isEqualTo(10)
        assertThat(detail.subtasks[0].focusedSeconds).isEqualTo(30)
        assertThat(detail.subtasks[0].completedAt).isEqualTo(Instant.parse("2026-10-05T02:00:00Z"))
        assertThat(detail.subtasks[1].completedAt).isNull()
        assertThat(task("broken", remindAt = "곧").toPlanTaskDetail(emptyList())!!.remindAt).isNull()
    }

    private fun task(
        id: String,
        parentId: String? = null,
        title: String = id,
        memo: String? = null,
        plannedFor: String? = "2026-10-05",
        status: String = "active",
        estimatedMinutes: Int? = null,
        isSample: Boolean = false,
        dueTime: String? = null,
        plannedTime: String? = null,
        createdAt: String = "2026-10-01T00:00:00.000Z",
        remindAt: String? = null,
        focusedSeconds: Int = 0,
        completedAt: String? = null,
    ) = TaskEntity(
        id = id,
        title = title,
        memo = memo,
        estimatedMinutes = estimatedMinutes,
        dueTime = dueTime,
        plannedFor = plannedFor,
        plannedTime = plannedTime,
        status = status,
        parentId = parentId,
        sortOrder = 1024,
        createdAt = createdAt,
        updatedAt = createdAt,
        remindAt = remindAt,
        focusedSeconds = focusedSeconds,
        completedAt = completedAt,
        isSample = isSample,
    )
}
