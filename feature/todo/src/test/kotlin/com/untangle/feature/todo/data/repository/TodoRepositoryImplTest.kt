package com.untangle.feature.todo.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.taskEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class TodoRepositoryImplTest {

    private val dao = mockk<TaskDao>(relaxUnitFun = true)
    private val transactions = mockk<TransactionRunner>()
    private var inTransaction = false
    private val dayStart = LocalDateTime.of(2026, 9, 9, 0, 0)

    private fun repositoryAt(nowLocal: LocalDateTime, zone: ZoneId = ZoneOffset.UTC) =
        TodoRepositoryImpl(dao, transactions, Clock.fixed(nowLocal.atZone(zone).toInstant(), zone))

    private val repository = repositoryAt(dayStart)

    private val isoMillis = Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$""")

    private val uuidShape = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""")

    private val today = "2026-09-09"

    @Before
    fun setUp() {
        coEvery { transactions.run<Any?>(any()) } coAnswers {
            inTransaction = true
            try {
                firstArg<suspend () -> Any?>().invoke()
            } finally {
                inTransaction = false
            }
        }
    }

    @Test
    fun add_buildsActiveEntity_claimsSortOrderBeforeUpsert_returnsGeneratedId() = runTest {
        val entitySlot = slot<TaskEntity>()
        coEvery { dao.nextSortOrder(null) } returns 2048L
        coEvery { dao.upsert(capture(entitySlot)) } returns Unit

        val id = repository.add(
            title = "우유 사기",
            estimatedMinutes = 25,
            parentId = null,
            memo = "메모",
        )

        val entity = entitySlot.captured
        assertThat(entity.status).isEqualTo("active")
        assertThat(entity.importance).isEqualTo(3) // LOW의 wire 코드
        assertThat(entity.title).isEqualTo("우유 사기")
        assertThat(entity.memo).isEqualTo("메모")
        assertThat(entity.estimatedMinutes).isEqualTo(25)
        assertThat(entity.parentId).isNull()
        assertThat(entity.sortOrder).isEqualTo(2048L)
        assertThat(entity.createdAt).isEqualTo(entity.updatedAt)
        assertThat(isoMillis.matches(entity.createdAt)).isTrue()
        assertThat(entity.plannedFor).isNull()
        assertThat(entity.plannedTime).isNull()
        assertThat(entity.remindAt).isNull()
        assertThat(entity.editedAt).isNull()
        assertThat(entity.deletedAt).isNull()
        assertThat(uuidShape.matches(entity.id)).isTrue()
        assertThat(id).isEqualTo(entity.id)

        // gap 슬롯은 upsert **전에** 확보한다 — UUID PK는 삽입 순서를 담지 않는다.
        coVerifyOrder {
            dao.nextSortOrder(null)
            dao.upsert(any())
        }
    }

    @Test
    fun add_subtask_passesParentIdToSortOrderAndEntity() = runTest {
        val entitySlot = slot<TaskEntity>()
        coEvery { dao.nextSortOrder("parent-1") } returns 1024L
        coEvery { dao.getTask("parent-1") } returns null
        coEvery { dao.upsert(capture(entitySlot)) } returns Unit

        repository.add(
            title = "하위 단계",
            estimatedMinutes = null,
            parentId = "parent-1",
            memo = null,
        )

        assertThat(entitySlot.captured.parentId).isEqualTo("parent-1")
        assertThat(entitySlot.captured.importance).isEqualTo(3) // LOW -> 3
        assertThat(entitySlot.captured.status).isEqualTo("active")
        // 홈 쿼리는 부모만 필터해 동작엔 영향이 없지만, 축이 비어 있는 행(planned_for = NULL)을 남기지 않는다.
        assertThat(entitySlot.captured.plannedFor).isEqualTo(logicalTodayKey())
        assertThat(entitySlot.captured.plannedTime).isNull()
        coVerify(exactly = 1) { dao.nextSortOrder("parent-1") }
    }

    @Test
    fun add_alwaysStoresLowImportanceCode() = runTest {
        // 우선순위 UI가 은퇴해 호출부가 중요도를 전달할 수 없다 — 컬럼은 AI·서버가 채우는 값으로 남는다.
        val entitySlot = slot<TaskEntity>()
        coEvery { dao.nextSortOrder(any()) } returns 1024L
        coEvery { dao.getTask(any()) } returns null
        coEvery { dao.upsert(capture(entitySlot)) } returns Unit

        repository.add(title = "제목만", estimatedMinutes = null)
        assertThat(entitySlot.captured.importance).isEqualTo(3)

        repository.add(title = "메모까지", estimatedMinutes = 45, memo = "메모")
        assertThat(entitySlot.captured.importance).isEqualTo(3)

        repository.add(title = "하위", estimatedMinutes = null, parentId = "p1")
        assertThat(entitySlot.captured.importance).isEqualTo(3)
    }

    @Test
    fun add_subtaskUnderSampleParent_followsParentSampleFlag() = runTest {
        val entitySlot = slot<TaskEntity>()
        coEvery { dao.nextSortOrder(any()) } returns 1024L
        coEvery { dao.upsert(capture(entitySlot)) } returns Unit
        coEvery { dao.getTask("sample") } returns taskEntity(id = "sample", isSample = true)
        coEvery { dao.getTask("real") } returns taskEntity(id = "real")

        repository.add(title = "샘플 하위", estimatedMinutes = null, parentId = "sample")
        assertThat(entitySlot.captured.isSample).isTrue()

        repository.add(title = "일반 하위", estimatedMinutes = null, parentId = "real")
        assertThat(entitySlot.captured.isSample).isFalse()

        repository.add(title = "최상위", estimatedMinutes = null)
        assertThat(entitySlot.captured.isSample).isFalse()
    }

    @Test
    fun updateDetails_stampsEditedAndUpdated_withoutImportance() = runTest {
        val editedSlot = slot<String>()
        val updatedSlot = slot<String>()
        coEvery {
            dao.updateDetails(any(), any(), any(), any(), capture(editedSlot), capture(updatedSlot))
        } returns Unit

        repository.updateDetails(
            id = "id1",
            title = "새 제목",
            memo = "메모",
            estimatedMinutes = 10,
        )

        // importance는 부분 업데이트에 실리지 않는다 — 저장된 코드가 상세 편집을 살아남아야 한다.
        coVerify(exactly = 1) {
            dao.updateDetails(
                id = "id1",
                title = "새 제목",
                memo = "메모",
                estimatedMinutes = 10,
                editedAt = any(),
                updatedAt = any(),
            )
        }
        // 사용자 편집은 edited_at(AI "locked" 마커)과 updated_at을 함께 찍는다.
        assertThat(editedSlot.captured).isEqualTo(updatedSlot.captured)
        assertThat(isoMillis.matches(editedSlot.captured)).isTrue()
    }

    @Test
    fun updateTitle_stampsSameEditedAndUpdated_inIsoFormat() = runTest {
        val editedSlot = slot<String>()
        val updatedSlot = slot<String>()
        coEvery {
            dao.updateTitle(any(), any(), capture(editedSlot), capture(updatedSlot))
        } returns Unit

        repository.updateTitle(id = "sub-1", title = "1단계 다시")

        coVerify(exactly = 1) {
            dao.updateTitle(id = "sub-1", title = "1단계 다시", editedAt = any(), updatedAt = any())
        }
        assertThat(editedSlot.captured).isEqualTo(updatedSlot.captured)
        assertThat(isoMillis.matches(editedSlot.captured)).isTrue()
        coVerify(exactly = 0) { dao.updateDetails(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun setRemindAt_writesRemindAtAndUpdatedOnly_leavingEditedAtUntouched() = runTest {
        val updatedSlot = slot<String>()
        coEvery { dao.setRemindAt(any(), any(), capture(updatedSlot)) } returns Unit

        val saved = repository.setRemindAt("id1", Instant.parse("2026-09-09T23:59:00Z"))

        assertThat(saved).isTrue()
        coVerify(exactly = 1) { dao.setRemindAt("id1", "2026-09-09T23:59:00.000Z", any()) }
        assertThat(isoMillis.matches(updatedSlot.captured)).isTrue()
        // edited_at을 쓰는 경로는 이 둘뿐 — 시각 지정이 AI locked 마커를 건드리면 안 된다.
        coVerify(exactly = 0) { dao.updateDetails(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.updateTitle(any(), any(), any(), any()) }
    }

    @Test
    fun setRemindAt_null_clearsColumn() = runTest {
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val saved = repository.setRemindAt("id1", null)

        assertThat(saved).isTrue()
        coVerify(exactly = 1) { dao.setRemindAt("id1", null, any()) }
    }

    @Test
    fun setRemindAt_exactlyNow_isSaved() = runTest {
        val repository = repositoryAt(LocalDateTime.of(2026, 9, 9, 10, 0))

        val saved = repository.setRemindAt("id1", Instant.parse("2026-09-09T10:00:00Z"))

        assertThat(saved).isTrue()
        coVerify(exactly = 1) { dao.setRemindAt("id1", "2026-09-09T10:00:00.000Z", any()) }
    }

    @Test
    fun setRemindAt_pastTime_returnsFalse_andNeverWrites() = runTest {
        val repository = repositoryAt(LocalDateTime.of(2026, 9, 9, 10, 0))

        val saved = repository.setRemindAt("id1", Instant.parse("2026-09-09T09:00:00Z"))

        assertThat(saved).isFalse()
        coVerify(exactly = 0) { dao.setRemindAt(any(), any(), any()) }
    }

    @Test
    fun setStatus_stampsUpdatedOnly_inIsoFormat() = runTest {
        val updatedSlot = slot<String>()
        coEvery { dao.setStatus(any(), any(), any(), capture(updatedSlot)) } returns Unit
        coEvery { dao.completeParentIfSubtasksDone(any(), any(), any()) } returns 0

        val cascaded = repository.setStatus("id1", TaskStatus.DONE)

        assertThat(cascaded).isNull()
        coVerify(exactly = 1) {
            dao.setStatus(id = "id1", status = "done", completedAt = any(), updatedAt = any())
        }
        assertThat(isoMillis.matches(updatedSlot.captured)).isTrue()
    }

    @Test
    fun setStatus_completesParentWithSameStamp_whenLastSubtaskIsDone() = runTest {
        val stamps = mutableListOf<String>()
        coEvery { dao.setStatus(any(), any(), any(), capture(stamps)) } returns Unit
        coEvery { dao.completeParentIfSubtasksDone("s2", any(), capture(stamps)) } returns 1
        coEvery { dao.parentIdOf("s2") } returns "p1"

        val cascaded = repository.setStatus("s2", TaskStatus.DONE)

        // 하위를 다 끝내면 할 일이 끝난 것이다 — 부모의 완료 스탬프는 하위와 같다.
        assertThat(cascaded).isEqualTo("p1")
        assertThat(stamps.toSet()).hasSize(1)
    }

    @Test
    fun setStatus_doesNotTouchParent_whenUnchecking() = runTest {
        coEvery { dao.setStatus(any(), any(), any(), any()) } returns Unit

        assertThat(repository.setStatus("s2", TaskStatus.ACTIVE)).isNull()

        coVerify(exactly = 0) { dao.completeParentIfSubtasksDone(any(), any(), any()) }
    }

    @Test
    fun setStatus_mapsEachStatusToCanonicalCode() = runTest {
        coEvery { dao.setStatus(any(), any(), any(), any()) } returns Unit
        coEvery { dao.completeParentIfSubtasksDone(any(), any(), any()) } returns 0

        repository.setStatus("a", TaskStatus.ACTIVE)
        repository.setStatus("b", TaskStatus.DONE)
        repository.setStatus("c", TaskStatus.ARCHIVED)

        coVerify(exactly = 1) { dao.setStatus("a", "active", null, any()) }
        coVerify(exactly = 1) { dao.setStatus("b", "done", any(), any()) }
        coVerify(exactly = 1) { dao.setStatus("c", "archived", null, any()) }
    }

    @Test
    fun setStatus_done_stampsCompletedAt_matchingUpdatedAt() = runTest {
        val completedSlot = slot<String>()
        val updatedSlot = slot<String>()
        coEvery {
            dao.setStatus(any(), any(), capture(completedSlot), capture(updatedSlot))
        } returns Unit
        coEvery { dao.completeParentIfSubtasksDone(any(), any(), any()) } returns 0

        repository.setStatus("id1", TaskStatus.DONE)

        assertThat(isoMillis.matches(completedSlot.captured)).isTrue()
        assertThat(completedSlot.captured).isEqualTo(updatedSlot.captured)
    }

    @Test
    fun setStatus_leavingDone_clearsCompletedAt() = runTest {
        coEvery { dao.setStatus(any(), any(), any(), any()) } returns Unit

        repository.setStatus("id1", TaskStatus.ACTIVE)

        coVerify(exactly = 1) { dao.setStatus("id1", "active", completedAt = null, updatedAt = any()) }
    }

    @Test
    fun delete_softDeletes_stampsDeletedAndUpdated() = runTest {
        val deletedSlot = slot<String>()
        val updatedSlot = slot<String>()
        coEvery { dao.softDeleteWithSubtasks(any(), capture(deletedSlot), capture(updatedSlot)) } returns Unit

        repository.delete("id1")

        coVerify(exactly = 1) { dao.softDeleteWithSubtasks(id = "id1", deletedAt = any(), updatedAt = any()) }
        assertThat(deletedSlot.captured).isEqualTo(updatedSlot.captured)
        assertThat(isoMillis.matches(deletedSlot.captured)).isTrue()
    }

    @Test
    fun setSchedule_writesDateTimeAndRemindAtInOneTransactionWithTheSameStamp() = runTest {
        val repository = repositoryAt(LocalDateTime.of(2026, 9, 9, 10, 0))
        val writtenInTransaction = mutableListOf<Boolean>()
        val dateStamp = slot<String>()
        val remindStamp = slot<String>()
        coEvery { dao.setPlannedDateTime(any(), any(), any(), capture(dateStamp)) } coAnswers {
            writtenInTransaction += inTransaction
        }
        coEvery { dao.setRemindAt(any(), any(), capture(remindStamp)) } coAnswers {
            writtenInTransaction += inTransaction
        }

        val saved = repository.setSchedule(
            "id1",
            LocalDate.of(2026, 9, 10),
            LocalTime.of(9, 30),
            Instant.parse("2026-09-10T00:00:00Z"),
        )

        assertThat(saved).isTrue()
        coVerify(exactly = 1) { dao.setPlannedDateTime("id1", "2026-09-10", "09:30", any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id1", "2026-09-10T00:00:00.000Z", any()) }
        assertThat(writtenInTransaction).containsExactly(true, true)
        assertThat(dateStamp.captured).isEqualTo(remindStamp.captured)
        assertThat(isoMillis.matches(dateStamp.captured)).isTrue()
    }

    @Test
    fun setSchedule_nullDayStartTimeAndRemindAt_clearEveryColumn() = runTest {
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val saved = repository.setSchedule("id1", day = null, startTime = null, remindAt = null)

        assertThat(saved).isTrue()
        coVerify(exactly = 1) { dao.setPlannedDateTime("id1", null, null, any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id1", null, any()) }
        coVerify(exactly = 0) { dao.getTask(any()) }
    }

    @Test
    fun setSchedule_pastRemindAtDifferentFromStored_writesNullAndReturnsFalse() = runTest {
        val repository = repositoryAt(LocalDateTime.of(2026, 9, 9, 10, 0))
        coEvery { dao.getTask("id1") } returns taskEntity(id = "id1", remindAt = "2026-09-09T12:00:00.000Z")
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val saved = repository.setSchedule(
            "id1",
            LocalDate.of(2026, 9, 9),
            LocalTime.NOON,
            Instant.parse("2026-09-09T09:00:00Z"),
        )

        assertThat(saved).isFalse()
        coVerify(exactly = 1) { dao.setPlannedDateTime("id1", "2026-09-09", "12:00", any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id1", null, any()) }
    }

    @Test
    fun setSchedule_pastRemindAtSameAsStored_keepsItAndReturnsTrue() = runTest {
        val repository = repositoryAt(LocalDateTime.of(2026, 9, 9, 10, 0))
        // 저장된 값이 밀리초 표기가 아니어도 같은 시각이면 손대지 않은 알림이다.
        coEvery { dao.getTask("id1") } returns taskEntity(id = "id1", remindAt = "2026-09-09T09:00:00Z")
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val saved = repository.setSchedule("id1", LocalDate.of(2026, 9, 10), null, Instant.parse("2026-09-09T09:00:00Z"))

        assertThat(saved).isTrue()
        coVerify(exactly = 1) { dao.setPlannedDateTime("id1", "2026-09-10", null, any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id1", "2026-09-09T09:00:00.000Z", any()) }
    }

    @Test
    fun setSchedule_neverStampsEditedAt() = runTest {
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        repository.setSchedule("id1", LocalDate.of(2026, 9, 10), LocalTime.NOON, null)

        coVerify(exactly = 0) { dao.updateDetails(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.updateTitle(any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.setEstimatedMinutes(any(), any(), any(), any()) }
    }

    @Test
    fun delete_returnsTheStampItPassedToTheDao() = runTest {
        val deletedSlot = slot<String>()
        coEvery { dao.softDeleteWithSubtasks(any(), capture(deletedSlot), any()) } returns Unit

        val deletedAt = repository.delete("id1")

        assertThat(deletedAt).isEqualTo(deletedSlot.captured)
    }

    @Test
    fun restore_passesTheGivenDeletedAtAndStampsUpdatedAtNow() = runTest {
        val updatedSlot = slot<String>()
        coEvery { dao.restoreSoftDeleted(any(), any(), capture(updatedSlot)) } returns Unit

        repository.restore("id1", deletedAt = "2026-09-09T08:00:00.000Z")

        coVerify(exactly = 1) { dao.restoreSoftDeleted("id1", "2026-09-09T08:00:00.000Z", any()) }
        assertThat(isoMillis.matches(updatedSlot.captured)).isTrue()
    }

    @Test
    fun setSchedules_writesEveryRowInOneTransactionWithTheSameStamp() = runTest {
        val repository = repositoryAt(LocalDateTime.of(2026, 9, 9, 10, 0))
        val writtenInTransaction = mutableListOf<Boolean>()
        val stamps = mutableListOf<String>()
        coEvery { dao.setPlannedDateTime(any(), any(), any(), capture(stamps)) } coAnswers {
            writtenInTransaction += inTransaction
        }
        coEvery { dao.setRemindAt(any(), any(), capture(stamps)) } coAnswers {
            writtenInTransaction += inTransaction
        }

        val rejected = repository.setSchedules(
            LocalDate.of(2026, 9, 10),
            LocalTime.of(9, 30),
            mapOf("id1" to Instant.parse("2026-09-10T00:00:00Z"), "id2" to null),
        )

        assertThat(rejected).isEmpty()
        coVerify(exactly = 1) { dao.setPlannedDateTime("id1", "2026-09-10", "09:30", any()) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("id2", "2026-09-10", "09:30", any()) }
        assertThat(writtenInTransaction).containsExactly(true, true, true, true)
        assertThat(stamps.toSet()).hasSize(1)
        assertThat(isoMillis.matches(stamps.first())).isTrue()
        coVerify(exactly = 1) { transactions.run<Any?>(any()) }
    }

    @Test
    fun setSchedules_writesEachRowsOwnRemindAt() = runTest {
        val repository = repositoryAt(LocalDateTime.of(2026, 9, 9, 10, 0))
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        repository.setSchedules(
            LocalDate.of(2026, 9, 10),
            null,
            mapOf(
                "id1" to Instant.parse("2026-09-10T00:00:00Z"),
                "id2" to Instant.parse("2026-09-11T01:30:00Z"),
                "id3" to null,
            ),
        )

        coVerify(exactly = 1) { dao.setRemindAt("id1", "2026-09-10T00:00:00.000Z", any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id2", "2026-09-11T01:30:00.000Z", any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id3", null, any()) }
    }

    @Test
    fun setSchedules_nullDayStartTimeAndRemindAt_clearEveryColumn() = runTest {
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val rejected = repository.setSchedules(day = null, startTime = null, remindAts = mapOf("id1" to null, "id2" to null))

        assertThat(rejected).isEmpty()
        coVerify(exactly = 1) { dao.setPlannedDateTime("id1", null, null, any()) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("id2", null, null, any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id1", null, any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id2", null, any()) }
        coVerify(exactly = 0) { dao.getTask(any()) }
    }

    @Test
    fun setSchedules_pastRemindAtDifferentFromStored_writesNullAndReturnsTheId() = runTest {
        val repository = repositoryAt(LocalDateTime.of(2026, 9, 9, 10, 0))
        coEvery { dao.getTask("id1") } returns taskEntity(id = "id1", remindAt = "2026-09-09T12:00:00.000Z")
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val rejected = repository.setSchedules(
            LocalDate.of(2026, 9, 9),
            LocalTime.NOON,
            mapOf("id1" to Instant.parse("2026-09-09T09:00:00Z"), "id2" to Instant.parse("2026-09-09T11:00:00Z")),
        )

        assertThat(rejected).containsExactly("id1")
        coVerify(exactly = 1) { dao.setPlannedDateTime("id1", "2026-09-09", "12:00", any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id1", null, any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id2", "2026-09-09T11:00:00.000Z", any()) }
    }

    @Test
    fun setSchedules_pastRemindAtSameAsStored_keepsIt() = runTest {
        val repository = repositoryAt(LocalDateTime.of(2026, 9, 9, 10, 0))
        // 저장된 값이 밀리초 표기가 아니어도 같은 시각이면 손대지 않은 알림이다.
        coEvery { dao.getTask("id1") } returns taskEntity(id = "id1", remindAt = "2026-09-09T09:00:00Z")
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val rejected = repository.setSchedules(
            LocalDate.of(2026, 9, 10),
            null,
            mapOf("id1" to Instant.parse("2026-09-09T09:00:00Z")),
        )

        assertThat(rejected).isEmpty()
        coVerify(exactly = 1) { dao.setPlannedDateTime("id1", "2026-09-10", null, any()) }
        coVerify(exactly = 1) { dao.setRemindAt("id1", "2026-09-09T09:00:00.000Z", any()) }
    }

    @Test
    fun setSchedules_neverStampsEditedAt() = runTest {
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        repository.setSchedules(LocalDate.of(2026, 9, 10), LocalTime.NOON, mapOf("id1" to null, "id2" to null))

        coVerify(exactly = 0) { dao.updateDetails(any(), any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.updateTitle(any(), any(), any(), any()) }
        coVerify(exactly = 0) { dao.setEstimatedMinutes(any(), any(), any(), any()) }
    }

    @Test
    fun deleteAll_softDeletesEveryRowWithSubtasksInOneTransactionWithOneStamp() = runTest {
        val writtenInTransaction = mutableListOf<Boolean>()
        val deletedStamps = mutableListOf<String>()
        val updatedStamps = mutableListOf<String>()
        coEvery {
            dao.softDeleteWithSubtasks(any(), capture(deletedStamps), capture(updatedStamps))
        } coAnswers {
            writtenInTransaction += inTransaction
        }

        val deletedAt = repository.deleteAll(listOf("id1", "id2"))

        coVerify(exactly = 1) { dao.softDeleteWithSubtasks("id1", any(), any()) }
        coVerify(exactly = 1) { dao.softDeleteWithSubtasks("id2", any(), any()) }
        assertThat(writtenInTransaction).containsExactly(true, true)
        assertThat(deletedStamps.toSet()).containsExactly(deletedAt)
        assertThat(updatedStamps.toSet()).containsExactly(deletedAt)
        assertThat(isoMillis.matches(deletedAt)).isTrue()
        coVerify(exactly = 1) { transactions.run<Any?>(any()) }
    }

    @Test
    fun restoreAll_restoresEveryRowWithTheGivenDeletedAtInOneTransaction() = runTest {
        val writtenInTransaction = mutableListOf<Boolean>()
        val updatedStamps = mutableListOf<String>()
        coEvery { dao.restoreSoftDeleted(any(), any(), capture(updatedStamps)) } coAnswers {
            writtenInTransaction += inTransaction
        }

        repository.restoreAll(listOf("id1", "id2"), deletedAt = "2026-09-09T08:00:00.000Z")

        coVerify(exactly = 1) { dao.restoreSoftDeleted("id1", "2026-09-09T08:00:00.000Z", any()) }
        coVerify(exactly = 1) { dao.restoreSoftDeleted("id2", "2026-09-09T08:00:00.000Z", any()) }
        assertThat(writtenInTransaction).containsExactly(true, true)
        assertThat(updatedStamps.toSet()).hasSize(1)
        assertThat(isoMillis.matches(updatedStamps.first())).isTrue()
        coVerify(exactly = 1) { transactions.run<Any?>(any()) }
    }

    @Test
    fun observeHomeTasks_mapsBothStatusBlocksToDomain_withEmptySubtasks() = runTest {
        every { dao.observeHome(any()) } returns flowOf(
            listOf(
                taskEntity(id = "a", title = "활성", status = "active"),
                taskEntity(id = "d", title = "완료", status = "done"),
            ),
        )

        val mapped = repository.observeHomeTasks().first()

        // 홈은 status를 보고 두 블록으로 가르므로 매핑이 그 축을 정확히 옮겨야 한다.
        assertThat(mapped.map { it.id }).containsExactly("a", "d").inOrder()
        assertThat(mapped.map { it.status })
            .containsExactly(TaskStatus.ACTIVE, TaskStatus.DONE).inOrder()
        assertThat(mapped.first().title).isEqualTo("활성")
        assertThat(mapped.flatMap { it.subtasks }).isEmpty()
    }

    @Test
    fun observeHomeTasks_attachesChildRowsFromTheSameEmissionToTheirParents() = runTest {
        every { dao.observeHome(any()) } returns flowOf(
            listOf(
                taskEntity(id = "p1", status = "active"),
                taskEntity(id = "s1", parentId = "p1", status = "done"),
                taskEntity(id = "s2", parentId = "p1", status = "active"),
                taskEntity(id = "p2", status = "active"),
            ),
        )

        val mapped = repository.observeHomeTasks().first()

        assertThat(mapped.map { it.id }).containsExactly("p1", "p2").inOrder()
        assertThat(mapped.first { it.id == "p1" }.subtasks.map { it.id }).containsExactly("s1", "s2").inOrder()
        assertThat(mapped.first { it.id == "p2" }.subtasks).isEmpty()
    }

    @Test
    fun observeHomeTasks_asksForCompletionsSinceTodaysMidnight_atTheLastMinute() = runTest {
        // 딱 이 값으로만 스텁했으므로 레포지토리가 다른 값을 넘기면 mockk가 스텁 없음으로 실패한다.
        every { dao.observeHome("2026-01-31T00:00:00.000Z") } returns flowOf(emptyList())

        repositoryAt(LocalDateTime.of(2026, 1, 31, 23, 59)).observeHomeTasks().first()

        verify(exactly = 1) { dao.observeHome("2026-01-31T00:00:00.000Z") }
    }

    @Test
    fun observeHomeTasks_lowerBoundIsTheDeviceZonesMidnight_notUtcs() = runTest {
        // 서울 09-09 03:00은 UTC로 09-08 18:00이다. UTC 날짜로 자정을 잡으면 09-08T00:00Z가 되어 스텁과 어긋난다.
        every { dao.observeHome("2026-09-08T15:00:00.000Z") } returns flowOf(emptyList())

        repositoryAt(LocalDateTime.of(2026, 9, 9, 3, 0), ZoneId.of("Asia/Seoul")).observeHomeTasks().first()

        verify(exactly = 1) { dao.observeHome("2026-09-08T15:00:00.000Z") }
    }

    @Test
    fun hasTodayTodos_rowsPlannedForToday_returnsTrue() = runTest {
        // 딱 오늘 키로만 스텁했다 — 기준일이 틀리면 다른 날의 행이 오늘 할 일로 읽힌다.
        coEvery { dao.getTasksPlannedFor(today) } returns listOf(taskEntity(id = "r1", status = "done"))

        assertThat(repository.hasTodayTodos()).isTrue()
    }

    @Test
    fun hasTodayTodos_noRowsPlannedForToday_returnsFalse() = runTest {
        coEvery { dao.getTasksPlannedFor(today) } returns emptyList()

        assertThat(repository.hasTodayTodos()).isFalse()
    }
}
