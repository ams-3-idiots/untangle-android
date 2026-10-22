package com.untangle.feature.plan.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.model.PlanDayRow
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
        ).toRows().toPlanTasks()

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
        ).toRows().toPlanTasks()

        assertThat(tasks.single().subtaskCount).isEqualTo(3)
        assertThat(tasks.single().completedSubtaskCount).isEqualTo(2)
    }

    @Test
    fun `하위 작업은 하루 스트림이 낸 만든 순서가 아니라 sort_order 순으로 싣고 개수도 그 목록에서 센다`() {
        val tasks = listOf(
            task("p"),
            task("s1", parentId = "p", title = "첫째로 만듦", sortOrder = 3072, createdAt = "2026-10-01T00:00:01.000Z"),
            task("s2", parentId = "p", title = "둘째로 만듦", sortOrder = 1024, status = "done", createdAt = "2026-10-01T00:00:02.000Z"),
            task("s3", parentId = "p", title = "셋째로 만듦", sortOrder = 2048, createdAt = "2026-10-01T00:00:03.000Z"),
        ).toRows().toPlanTasks()

        val parent = tasks.single()
        assertThat(parent.subtasks.map { it.id }).containsExactly("s2", "s3", "s1").inOrder()
        assertThat(parent.subtasks.map { it.title }).containsExactly("둘째로 만듦", "셋째로 만듦", "첫째로 만듦").inOrder()
        assertThat(parent.subtasks.map { it.isDone }).containsExactly(true, false, false).inOrder()
        assertThat(parent.subtaskCount).isEqualTo(3)
        assertThat(parent.completedSubtaskCount).isEqualTo(1)
    }

    @Test
    fun `하위가 없으면 둘 다 0이고 완료 상태는 상위 행에서 읽는다`() {
        val tasks = listOf(task("a", status = "done"), task("b")).toRows().toPlanTasks()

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
        ).toRows().toPlanTasks()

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
        ).toRows().toPlanTasks()

        assertThat(tasks.map { it.id }).containsExactly("B", "A", "C", "D", "F", "E", "G").inOrder()
    }

    @Test
    fun `원본 값은 그대로 옮긴다`() {
        val tasks = listOf(
            task("b", title = "둘째", plannedFor = "2026-10-04", estimatedMinutes = null, isSample = true, createdAt = "2026-10-01T00:00:02.000Z"),
            task("a", title = "첫째", plannedFor = "2026-10-05", estimatedMinutes = 25, importance = 2, sortOrder = 3072, createdAt = "2026-10-01T00:00:01.000Z"),
        ).toRows().toPlanTasks()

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
        assertThat(byId.getValue("a").importance).isEqualTo(2)
        assertThat(byId.getValue("a").sortOrder).isEqualTo(3072L)
        assertThat(b.importance).isNull()
        assertThat(b.subtasks).isEmpty()
    }

    @Test
    fun `끌어 놓은 시각은 상위 행의 값을 옮기고 없으면 null이다`() {
        val tasks = listOf(
            PlanDayRow(task("dropped"), droppedAt = "2026-10-05T01:00:00.000Z"),
            PlanDayRow(task("never"), droppedAt = null),
            PlanDayRow(task("sOfDropped", parentId = "dropped"), droppedAt = "2026-10-05T02:00:00.000Z"),
        ).toPlanTasks()

        assertThat(tasks.associate { it.id to it.droppedAt })
            .containsExactly("dropped", "2026-10-05T01:00:00.000Z", "never", null)
    }

    @Test
    fun `planned_for가 없거나 깨진 상위 행은 건너뛰고 나머지는 남긴다`() {
        val tasks = listOf(
            task("broken", plannedFor = "내일"),
            task("sOfBroken", parentId = "broken"),
            task("missing", plannedFor = null),
            task("ok"),
            task("sOfOk", parentId = "ok"),
        ).toRows().toPlanTasks()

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
            plannedTime = "09:30",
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
        assertThat(detail.startTime).isEqualTo(LocalTime.of(9, 30))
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
        assertThat(task("broken", plannedTime = "아침").toPlanTaskDetail(emptyList())!!.startTime).isNull()
    }

    private fun List<TaskEntity>.toRows() = map { PlanDayRow(it, droppedAt = null) }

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
        remindAt: String? = null,
        importance: Int? = null,
        sortOrder: Long = 1024,
        completedAt: String? = null,
        createdAt: String = "2026-10-01T00:00:00.000Z",
        focusedSeconds: Int = 0,
    ) = TaskEntity(
        id = id,
        title = title,
        memo = memo,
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
        focusedSeconds = focusedSeconds,
        isSample = isSample,
    )
}
