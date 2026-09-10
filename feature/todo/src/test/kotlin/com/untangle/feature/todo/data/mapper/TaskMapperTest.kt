package com.untangle.feature.todo.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.TaskStatus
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
    fun importance_toCode_isIntegerCode() {
        assertThat(Importance.HIGH.toCode()).isEqualTo(1)
        assertThat(Importance.MEDIUM.toCode()).isEqualTo(2)
        assertThat(Importance.LOW.toCode()).isEqualTo(3)
    }

    @Test
    fun intToImportance_mapsKnownCodes() {
        assertThat(1.toImportance()).isEqualTo(Importance.HIGH)
        assertThat(2.toImportance()).isEqualTo(Importance.MEDIUM)
        assertThat(3.toImportance()).isEqualTo(Importance.LOW)
    }

    @Test
    fun importance_codeRoundTrip_isStable() {
        // LOW는 명시 케이스가 아니라 `else` 분기로 왕복한다(3 -> LOW).
        for (importance in Importance.entries) {
            assertThat(importance.toCode().toImportance()).isEqualTo(importance)
        }
    }

    @Test
    fun intToImportance_nullDegradesToLow() {
        // DIVERGENCE: feature:todo는 null -> LOW, feature:chat의 `TaskMapper.fromCode`는 null -> MEDIUM.
        // 둘 다 현행 확정 동작이라 여기서는 todo 쪽을 고정한다.
        val nullCode: Int? = null
        assertThat(nullCode.toImportance()).isEqualTo(Importance.LOW)
    }

    @Test
    fun intToImportance_outOfRangeDegradesToLow() {
        assertThat(0.toImportance()).isEqualTo(Importance.LOW)
        assertThat(4.toImportance()).isEqualTo(Importance.LOW)
        assertThat((-1).toImportance()).isEqualTo(Importance.LOW)
        assertThat(999.toImportance()).isEqualTo(Importance.LOW)
    }

    @Test
    fun toDomain_mapsEveryFieldWithEmptySubtasks() {
        val entity = taskEntity(
            id = "parent-1",
            title = "쓰레기 버리기",
            memo = "분리수거",
            importance = 1,
            estimatedMinutes = 15,
            sourceExcerpt = "원문 발췌",
            status = "done",
            parentId = null,
        )

        val domain = entity.toDomain()

        assertThat(domain.id).isEqualTo("parent-1")
        assertThat(domain.title).isEqualTo("쓰레기 버리기")
        assertThat(domain.memo).isEqualTo("분리수거")
        assertThat(domain.importance).isEqualTo(Importance.HIGH)
        assertThat(domain.estimatedMinutes).isEqualTo(15)
        assertThat(domain.sourceExcerpt).isEqualTo("원문 발췌")
        assertThat(domain.status).isEqualTo(TaskStatus.DONE)
        assertThat(domain.subtasks).isEmpty()
    }

    @Test
    fun toDomain_nullImportanceFallsBackToLow() {
        assertThat(taskEntity(importance = null).toDomain().importance).isEqualTo(Importance.LOW)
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
    fun toRevisitEntry_carriesOnlyIdTitleAndDoneState() {
        // 회고 화면이라 중요도/예상 시간/하위작업은 일부러 싣지 않는다(toDomain과 다른 지점).
        val entry = taskEntity(
            id = "row-7",
            title = "쓰레기 버리기",
            importance = 1,
            estimatedMinutes = 15,
            plannedFor = "2026-07-20",
            status = "done",
        ).toRevisitEntry()

        assertThat(entry.id).isEqualTo("row-7")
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
