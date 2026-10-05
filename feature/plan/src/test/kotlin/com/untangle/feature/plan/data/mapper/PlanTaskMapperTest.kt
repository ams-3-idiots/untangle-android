package com.untangle.feature.plan.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.model.TaskEntity
import java.time.LocalDate
import org.junit.Test

class PlanTaskMapperTest {

    @Test
    fun `상위의 예상 시간이 있으면 하위 합보다 먼저다`() {
        val tasks = listOf(
            task("p", estimatedMinutes = 25),
            task("s1", parentId = "p", estimatedMinutes = 10),
            task("s2", parentId = "p", estimatedMinutes = 20),
        ).toPlanTasks()

        assertThat(tasks.single().blockMinutes).isEqualTo(25)
    }

    @Test
    fun `상위에 예상 시간이 없으면 하위 합이고 비어 있는 하위는 0으로 센다`() {
        val tasks = listOf(
            task("p"),
            task("s1", parentId = "p", estimatedMinutes = 10),
            task("s2", parentId = "p", estimatedMinutes = 20),
            task("s3", parentId = "p"),
        ).toPlanTasks()

        assertThat(tasks.single().blockMinutes).isEqualTo(30)
        assertThat(tasks.single().estimatedMinutes).isNull()
    }

    @Test
    fun `예상 시간이 어디에도 없으면 60분이다`() {
        val tasks = listOf(task("a"), task("b"), task("s", parentId = "b")).toPlanTasks()

        assertThat(tasks.map { it.blockMinutes }).containsExactly(60, 60)
    }

    @Test
    fun `상위의 0분은 없는 값으로 보고 하위 합이나 60분을 쓴다`() {
        val tasks = listOf(
            task("withSubtasks", estimatedMinutes = 0),
            task("s", parentId = "withSubtasks", estimatedMinutes = 15),
            task("alone", estimatedMinutes = 0),
        ).toPlanTasks()

        assertThat(tasks.associate { it.id to it.blockMinutes })
            .containsExactly("withSubtasks", 15, "alone", 60)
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
    fun `시작 시각은 항상 null이다`() {
        val tasks = listOf(task("a"), task("b", dueTime = "09:30")).toPlanTasks()

        assertThat(tasks.map { it.startTime }).containsExactly(null, null)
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

    private fun task(
        id: String,
        parentId: String? = null,
        title: String = id,
        plannedFor: String? = "2026-10-05",
        status: String = "active",
        estimatedMinutes: Int? = null,
        isSample: Boolean = false,
        dueTime: String? = null,
        createdAt: String = "2026-10-01T00:00:00.000Z",
    ) = TaskEntity(
        id = id,
        title = title,
        estimatedMinutes = estimatedMinutes,
        dueTime = dueTime,
        plannedFor = plannedFor,
        status = status,
        parentId = parentId,
        sortOrder = 1024,
        createdAt = createdAt,
        updatedAt = createdAt,
        isSample = isSample,
    )
}
