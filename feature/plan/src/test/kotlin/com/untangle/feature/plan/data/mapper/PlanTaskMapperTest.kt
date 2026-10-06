package com.untangle.feature.plan.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.model.TaskEntity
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
        assertThat(tasks.single { it.id == "p" }.estimatedMinutes).isEqualTo(25)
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
        assertThat(tasks.associate { it.id to it.isDone }).containsExactly("a", true, "b", false)
    }

    @Test
    fun `시작 시각은 planned_time을 읽고 없거나 깨지면 null로 두되 행은 남긴다`() {
        val tasks = listOf(
            task("ok", plannedTime = "09:30"),
            task("none"),
            task("broken", plannedTime = "아침"),
            task("due", dueTime = "09:30"),
        ).toPlanTasks()

        assertThat(tasks.associate { it.id to it.startTime })
            .containsExactly("ok", LocalTime.of(9, 30), "none", null, "broken", null, "due", null)
    }

    @Test
    fun `상위 할 일은 할 일 탭 순서로 내보낸다`() {
        val tasks = listOf(
            task("G", status = "done", sortOrder = 1),
            task("C", importance = 1, sortOrder = 5),
            task("A", remindAt = "2026-10-05T18:00:00.000Z"),
            task("F", status = "done", completedAt = "2026-10-05T12:00:00.000Z"),
            task("D", sortOrder = 1),
            task("B", remindAt = "2026-10-05T09:00:00.000Z"),
            task("E", status = "done", completedAt = "2026-10-05T08:00:00.000Z"),
        ).toPlanTasks()

        assertThat(tasks.map { it.id }).containsExactly("B", "A", "C", "D", "F", "E", "G").inOrder()
    }

    @Test
    fun `원본 값은 그대로 옮긴다`() {
        val tasks = listOf(
            task("b", title = "둘째", plannedFor = "2026-10-04", estimatedMinutes = null, isSample = true, createdAt = "2026-10-01T00:00:02.000Z"),
            task("a", title = "첫째", plannedFor = "2026-10-05", estimatedMinutes = 25, createdAt = "2026-10-01T00:00:01.000Z"),
        ).toPlanTasks()

        val byId = tasks.associateBy { it.id }
        assertThat(byId.keys).containsExactly("a", "b")
        val b = byId.getValue("b")
        assertThat(b.title).isEqualTo("둘째")
        assertThat(b.plannedFor).isEqualTo(LocalDate.of(2026, 10, 4))
        assertThat(b.estimatedMinutes).isNull()
        assertThat(b.isSample).isTrue()
        assertThat(b.createdAt).isEqualTo("2026-10-01T00:00:02.000Z")
        assertThat(byId.getValue("a").estimatedMinutes).isEqualTo(25)
        assertThat(byId.getValue("a").isSample).isFalse()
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

    private fun task(
        id: String,
        parentId: String? = null,
        title: String = id,
        plannedFor: String? = "2026-10-05",
        status: String = "active",
        estimatedMinutes: Int? = null,
        isSample: Boolean = false,
        dueTime: String? = null,
        plannedTime: String? = null,
        remindAt: String? = null,
        importance: Int? = null,
        sortOrder: Long = 1024,
        completedAt: String? = null,
        createdAt: String = "2026-10-01T00:00:00.000Z",
    ) = TaskEntity(
        id = id,
        title = title,
        importance = importance,
        estimatedMinutes = estimatedMinutes,
        dueTime = dueTime,
        plannedTime = plannedTime,
        plannedFor = plannedFor,
        remindAt = remindAt,
        status = status,
        completedAt = completedAt,
        parentId = parentId,
        sortOrder = sortOrder,
        createdAt = createdAt,
        updatedAt = createdAt,
        isSample = isSample,
    )
}
