package com.untangle.feature.todo.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.taskEntity
import org.junit.Test
import java.time.Instant

class TaskMapperTest {

    @Test
    fun taskStatus_toCode_isCanonicalLowercase() {
        assertThat(TaskStatus.ACTIVE.toCode()).isEqualTo("active")
        assertThat(TaskStatus.DONE.toCode()).isEqualTo("done")
        assertThat(TaskStatus.ARCHIVED.toCode()).isEqualTo("archived")
    }

    @Test
    fun stringToTaskStatus_mapsCanonicalCodes() {
        assertThat("active".toTaskStatus()).isEqualTo(TaskStatus.ACTIVE)
        assertThat("done".toTaskStatus()).isEqualTo(TaskStatus.DONE)
        assertThat("archived".toTaskStatus()).isEqualTo(TaskStatus.ARCHIVED)
    }

    @Test
    fun taskStatus_codeRoundTrip_isStable() {
        for (status in TaskStatus.entries) {
            assertThat(status.toCode().toTaskStatus()).isEqualTo(status)
        }
    }

    @Test
    fun stringToTaskStatus_unknownOrEmpty_fallsBackToActive() {
        assertThat("".toTaskStatus()).isEqualTo(TaskStatus.ACTIVE)
        assertThat("weird".toTaskStatus()).isEqualTo(TaskStatus.ACTIVE)
        assertThat("ACTIVE".toTaskStatus()).isEqualTo(TaskStatus.ACTIVE)
        assertThat("Done".toTaskStatus()).isEqualTo(TaskStatus.ACTIVE)
    }

    @Test
    fun toDomain_mapsEveryFieldWithEmptySubtasks() {
        val entity = taskEntity(
            id = "parent-1",
            title = "쓰레기 버리기",
            memo = "분리수거",
            estimatedMinutes = 15,
            status = "done",
            parentId = null,
        )

        val domain = entity.toDomain()

        assertThat(domain.id).isEqualTo("parent-1")
        assertThat(domain.title).isEqualTo("쓰레기 버리기")
        assertThat(domain.memo).isEqualTo("분리수거")
        assertThat(domain.estimatedMinutes).isEqualTo(15)
        assertThat(domain.status).isEqualTo(TaskStatus.DONE)
        assertThat(domain.subtasks).isEmpty()
    }

    @Test
    fun toDomain_parsesRemindAtAsInstant() {
        val domain = taskEntity(remindAt = "2026-09-10T03:59:00.000Z").toDomain()
        assertThat(domain.remindAt).isEqualTo(Instant.parse("2026-09-10T03:59:00.000Z"))
    }

    @Test
    fun toDomain_nullOrUnparsableRemindAt_degradesToNull() {
        assertThat(taskEntity(remindAt = null).toDomain().remindAt).isNull()
        assertThat(taskEntity(remindAt = "오늘 저녁").toDomain().remindAt).isNull()
        assertThat(taskEntity(remindAt = "").toDomain().remindAt).isNull()
    }

    @Test
    fun toSubtask_isDoneOnlyWhenStatusDone() {
        assertThat(taskEntity(status = "done").toSubtask().isDone).isTrue()
        assertThat(taskEntity(status = "active").toSubtask().isDone).isFalse()
        assertThat(taskEntity(status = "archived").toSubtask().isDone).isFalse()
    }

    @Test
    fun toSubtask_mapsIdTitleAndParentId() {
        val subtask = taskEntity(id = "child-9", title = "1단계", parentId = "parent-1").toSubtask()
        assertThat(subtask.id).isEqualTo("child-9")
        assertThat(subtask.title).isEqualTo("1단계")
        assertThat(subtask.parentId).isEqualTo("parent-1")
    }

    @Test
    fun toSubtask_carriesEstimatedMinutes() {
        // AI 쪼개기가 채운 값은 하위작업에서도 화면까지 올라와야 한다(이 매퍼가 값을 버리던 지점).
        val subtask = taskEntity(id = "child-9", estimatedMinutes = 25, parentId = "parent-1").toSubtask()
        assertThat(subtask.estimatedMinutes).isEqualTo(25)
    }

    @Test
    fun toSubtask_nullEstimatedMinutesStaysNull() {
        // 미지정은 그대로 미지정 — importance와 달리 지어낼 폴백이 없다.
        assertThat(taskEntity(estimatedMinutes = null).toSubtask().estimatedMinutes).isNull()
    }

    @Test
    fun toSubtask_nullParentIdDegradesToEmptyString() {
        assertThat(taskEntity(parentId = null).toSubtask().parentId).isEqualTo("")
    }

    @Test
    fun toRevisitEntry_carriesOnlyTitleAndDoneState() {
        // 회고 화면이라 중요도/예상 시간/하위작업은 일부러 싣지 않는다(toDomain과 다른 지점).
        val entry = taskEntity(
            title = "쓰레기 버리기",
            estimatedMinutes = 15,
            plannedFor = "2026-07-20",
            status = "done",
        ).toRevisitEntry()

        assertThat(entry.title).isEqualTo("쓰레기 버리기")
        assertThat(entry.isDone).isTrue()
    }

    @Test
    fun toRevisitEntry_isDoneOnlyWhenStatusDone() {
        assertThat(taskEntity(status = "done").toRevisitEntry().isDone).isTrue()
        assertThat(taskEntity(status = "active").toRevisitEntry().isDone).isFalse()
        assertThat(taskEntity(status = "archived").toRevisitEntry().isDone).isFalse()
    }
}
