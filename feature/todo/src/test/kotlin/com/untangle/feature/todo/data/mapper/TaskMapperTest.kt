package com.untangle.feature.todo.data.mapper

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.feature.todo.taskEntity
import org.junit.Test

/**
 * Pure-function ACL contract for `data/mapper/TaskMapper.kt` (no mocks): the code↔enum round-trips
 * and the defensive fallbacks the #95 schema makes this feature responsible for on the read side.
 * The mapper extensions are `internal` in this same package, so they are called directly.
 *
 * NOTE — importance NULL/unknown fallback divergence (verified against the code, not the brief):
 * feature:todo's `Int?.toImportance()` degrades `null` **and** any out-of-domain code (0, 3, 4, …)
 * to `Importance.LOW` (the `else` branch — only 1→HIGH and 2→MEDIUM are explicit). This matches
 * feature:chat's `ChatDtoMappers.toImportanceOrLow` (also null→LOW), but feature:chat's own
 * `TaskMapper.fromCode` maps null→MEDIUM instead — a cross-feature divergence held here as the
 * current fixed behaviour (divergence-report material, not a bug to "fix").
 */
class TaskMapperTest {

    // ---- TaskStatus.toCode() <-> String.toTaskStatus() ----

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
        // Out-of-domain values degrade defensively (Room can't express CHECKs).
        assertThat("".toTaskStatus()).isEqualTo(TaskStatus.ACTIVE)
        assertThat("weird".toTaskStatus()).isEqualTo(TaskStatus.ACTIVE)
        // The `when` only matches lowercase — the retired uppercase enum-name storage also falls back.
        assertThat("ACTIVE".toTaskStatus()).isEqualTo(TaskStatus.ACTIVE)
        assertThat("Done".toTaskStatus()).isEqualTo(TaskStatus.ACTIVE)
    }

    // ---- Importance.toCode() <-> Int?.toImportance() ----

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
        // LOW round-trips via the `else` branch (3 -> LOW), not an explicit 3 case.
        for (importance in Importance.entries) {
            assertThat(importance.toCode().toImportance()).isEqualTo(importance)
        }
    }

    @Test
    fun intToImportance_nullDegradesToLow() {
        // NOTE (divergence): feature:todo maps null -> LOW. feature:chat's TaskMapper.fromCode
        // maps null -> MEDIUM. Both are current fixed behaviour; asserted here per todo's code.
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

    // ---- TaskEntity.toDomain() ----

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
        // Parents always map with an empty subtask list — children are joined on in the use case.
        assertThat(domain.subtasks).isEmpty()
    }

    @Test
    fun toDomain_nullImportanceFallsBackToLow() {
        assertThat(taskEntity(importance = null).toDomain().importance).isEqualTo(Importance.LOW)
    }

    // ---- TaskEntity.toSubtask() ----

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
        // #157: AI 쪼개기가 채워 저장한 `estimated_minutes`는 하위작업에서도 화면까지 올라와야 한다
        // (이 매퍼가 값을 버리던 유일한 지점 — 부모 toDomain은 처음부터 매핑하고 있었다).
        val subtask = taskEntity(id = "child-9", estimatedMinutes = 25, parentId = "parent-1").toSubtask()
        assertThat(subtask.estimatedMinutes).isEqualTo(25)
    }

    @Test
    fun toSubtask_nullEstimatedMinutesStaysNull() {
        // 미지정은 그대로 미지정 — importance와 달리 지어낼 폴백이 없다(행이 시간 없이 그려질 뿐).
        assertThat(taskEntity(estimatedMinutes = null).toSubtask().estimatedMinutes).isNull()
    }

    @Test
    fun toSubtask_nullParentIdDegradesToEmptyString() {
        // An unexpected null parent_id degrades to "" so the use case's groupBy simply never
        // attaches it (rather than crashing).
        assertThat(taskEntity(parentId = null).toSubtask().parentId).isEqualTo("")
    }

    // ---- TaskEntity.toRevisitEntry() (#141) ----

    @Test
    fun toRevisitEntry_carriesOnlyIdTitleAndDoneState() {
        // 회고 화면이라 중요도/예상 시간/하위작업은 일부러 싣지 않는다(toDomain과 다른 이유).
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
        // 보관·삭제 행은 애초에 DAO 쿼리가 걸러내지만, 매핑 자체는 'done'만 완료로 본다.
        assertThat(taskEntity(status = "archived").toRevisitEntry().isDone).isFalse()
    }
}
