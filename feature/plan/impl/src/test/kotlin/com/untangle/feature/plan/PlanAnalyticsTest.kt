package com.untangle.feature.plan

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.deeplink.Source
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.plan.domain.model.PlanSubtask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class PlanAnalyticsTest {
    private val analytics = RecordingAnalyticsHelper()
    private val at = Instant.parse("2026-09-18T09:00:00Z")

    @Test
    fun `편집 필드는 고정 순서이며 모든 변경도 100자 안에 들어간다`() {
        val origin = detail(
            id = "parent",
            title = "원래 제목",
            memo = "원래 메모",
            estimatedMinutes = 30,
            subtasks = listOf(subtask(id = "kept", title = "원래 단계"), subtask(id = "deleted")),
        )
        val saved = origin.copy(
            title = "새 제목",
            memo = "새 메모",
            estimatedMinutes = 15,
            isDone = true,
            remindAt = at,
            subtasks = listOf(
                origin.subtasks.first().copy(title = "바뀐 단계", isDone = true),
                subtask(id = "new", title = "새 단계"),
            ),
        )

        analytics.logPlanTaskEdited(origin, saved, elapsedMs = 1234L)

        val params = analytics.single("task_edited")
        val fields = "title,memo,estimate,status,remind_at,subtask_title,subtask_deleted,subtask_added,subtask_status"
        assertThat(params).containsExactly(
            "task_id", "parent",
            "is_sample", false,
            "fields", fields,
            "is_split", true,
            "memo_length", "새 메모".length,
            "elapsed_ms", 1234L,
            "source", "plan",
        )
        assertThat(fields.length).isAtMost(100)
        assertThat(params.values).containsNoneOf("새 제목", "새 메모", "바뀐 단계", "새 단계")
    }

    @Test
    fun `정규화 뒤 변경 없는 저장은 편집 이벤트가 없다`() {
        val origin = detail(memo = null)

        analytics.logPlanTaskEdited(origin, origin.copy(memo = "  "), elapsedMs = 1234L)

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `마지막 하위 할 일 삭제도 기존에 쪼갠 할 일의 편집으로 남는다`() {
        val origin = detail(subtasks = listOf(subtask()))

        analytics.logPlanTaskEdited(origin, origin.copy(subtasks = emptyList()), elapsedMs = 100L)

        val params = analytics.single("task_edited")
        assertThat(params["fields"]).isEqualTo("subtask_deleted")
        assertThat(params["is_split"]).isEqualTo(true)
    }

    @Test
    fun `하위 할 일 표시 순서만 바뀌면 편집으로 세지 않는다`() {
        val origin = detail(subtasks = listOf(subtask(id = "a"), subtask(id = "b")))

        analytics.logPlanTaskEdited(origin, origin.copy(subtasks = origin.subtasks.reversed()), elapsedMs = 100L)

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `알림은 설정과 수정과 해제가 별개의 사건이고 예약 id로 이전 예약과 연결된다`() {
        val later = at.plusSeconds(3600)

        analytics.logPlanReminderChanged("task", isSample = true, before = null, after = at)
        analytics.logPlanReminderChanged("task", isSample = false, before = at, after = later)
        analytics.logPlanReminderChanged("task", isSample = false, before = later, after = null)

        assertThat(analytics.single("reminder_set")).containsExactly(
            "task_id", "task",
            "is_sample", true,
            "reservation_id", "task:${at.toEpochMilli()}",
            "previous_reservation_id", null,
            "scheduled_at_ms", at.toEpochMilli(),
            "previous_scheduled_at_ms", null,
        )
        val updated = analytics.single("reminder_updated")
        assertThat(updated["reservation_id"]).isEqualTo("task:${later.toEpochMilli()}")
        assertThat(updated["previous_reservation_id"]).isEqualTo("task:${at.toEpochMilli()}")
        val cancelled = analytics.single("reminder_cancelled")
        assertThat(cancelled["reservation_id"]).isNull()
        assertThat(cancelled["previous_reservation_id"]).isEqualTo("task:${later.toEpochMilli()}")
    }

    @Test
    fun `푸시 출처로 오늘이나 오늘 할 일 추가가 열리면 push_opened 가 campaign_type 과 notification_id 로 기록되고 위젯 출처는 그대로 widget_opened 다`() {
        analytics.logPlanEntry(PlanRequest.ShowToday(id = "r1", source = Source.Push("daily_return", "n1")))
        analytics.logPlanEntry(PlanRequest.AddToday(id = "r2", source = Source.Push("today_completion", "n2")))
        analytics.logPlanEntry(PlanRequest.ShowToday(id = "r3", source = Source.Widget(3)))
        analytics.logPlanEntry(PlanRequest.OpenTask(taskId = "t1", id = "r4", isSample = false, source = Source.Push("daily_return", "n1")))

        assertThat(analytics.events.map { it.first }).containsExactly("push_opened", "push_opened", "widget_opened").inOrder()
        assertThat(analytics.events[0].second).containsExactly("campaign_type", "daily_return", "notification_id", "n1")
        assertThat(analytics.events[1].second).containsExactly("campaign_type", "today_completion", "notification_id", "n2")
        assertThat(analytics.single("widget_opened"))
            .containsExactly("target", "home", "remaining_count", 3, "widget_kind", "today")
    }

    @Test
    fun `변경 없는 알림은 이벤트가 없다`() {
        analytics.logPlanReminderChanged("task", isSample = false, before = at, after = at)
        analytics.logPlanReminderChanged("task", isSample = false, before = null, after = null)

        assertThat(analytics.events).isEmpty()
    }

    @Test
    fun `source plan은 네 이벤트에만 붙고 하위 할 일 task_created와 알림 이벤트에는 붙지 않는다`() {
        val origin = detail()
        analytics.logPlanTaskDetailViewed("task", isSample = false, isSplit = false)
        analytics.logPlanTodoEditOpened("task", isSample = false, isSplit = false)
        analytics.logPlanTaskEdited(origin, origin.copy(title = "새 제목"), elapsedMs = 1L)
        analytics.logPlanTaskStatusChanged(
            taskId = "task",
            isSample = false,
            toDone = true,
            sizeAtCreation = null,
            subtaskCount = 0,
            completedSubtasks = 0,
        )
        analytics.logPlanSubtaskCreated(
            taskId = "child",
            parentId = "task",
            isSample = false,
            sizeAtCreation = null,
            titleLength = 2,
        )
        analytics.logPlanReminderChanged("task", isSample = false, before = null, after = at)
        analytics.logPlanReminderChanged("task", isSample = false, before = at, after = at.plusSeconds(60))
        analytics.logPlanReminderChanged("task", isSample = false, before = at, after = null)

        val sourceByEvent = analytics.events.associate { (type, params) -> type to params["source"] }
        assertThat(sourceByEvent).containsExactly(
            "task_detail_viewed", "plan",
            "todo_edit_opened", "plan",
            "task_edited", "plan",
            "task_status_changed", "plan",
            "task_created", "manual",
            "reminder_set", null,
            "reminder_updated", null,
            "reminder_cancelled", null,
        )
        analytics.events.filter { it.first.startsWith("reminder_") }
            .forEach { assertThat(it.second).doesNotContainKey("source") }
    }

    private fun detail(
        id: String = "task",
        title: String = "제목",
        memo: String? = null,
        estimatedMinutes: Int? = null,
        subtasks: List<PlanSubtask> = emptyList(),
    ) = PlanTaskDetail(
        id = id,
        title = title,
        memo = memo,
        estimatedMinutes = estimatedMinutes,
        isDone = false,
        remindAt = null,
        plannedFor = LocalDate.of(2026, 10, 5),
        startTime = null,
        focusedSeconds = 0,
        isSample = false,
        subtasks = subtasks,
    )

    private fun subtask(id: String = "sub", title: String = "단계") =
        PlanSubtask(id = id, title = title, isDone = false, estimatedMinutes = null)

    private class RecordingAnalyticsHelper : AnalyticsHelper {
        val events = mutableListOf<Pair<String, Map<String, Any?>>>()

        override fun logEvent(type: String, params: Map<String, Any?>) {
            events += type to params
        }

        override fun setUserId(id: String?) = Unit

        override fun setUserProperty(name: String, value: String?) = Unit

        fun single(type: String): Map<String, Any?> = events.filter { it.first == type }.map { it.second }.single()
    }
}
