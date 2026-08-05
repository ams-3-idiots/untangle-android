package com.untangle.feature.todo.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.todo.RecordingAnalyticsHelper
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
import org.junit.Test
import java.time.LocalDate

class TodoRepositoryImplTest {

    private val dao = mockk<TaskDao>(relaxUnitFun = true)
    private val userPreferences = mockk<UserPreferencesDataSource>(relaxed = true)
    private val analytics = RecordingAnalyticsHelper()
    private val repository = TodoRepositoryImpl(dao, userPreferences, analytics)

    private val isoMillis = Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$""")

    private val uuidShape = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""")

    private val day = "2026-07-21"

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
        assertThat(entity.importance).isEqualTo(3) // LOW -> 3
        assertThat(entity.title).isEqualTo("우유 사기")
        assertThat(entity.memo).isEqualTo("메모")
        assertThat(entity.estimatedMinutes).isEqualTo(25)
        assertThat(entity.parentId).isNull()
        assertThat(entity.sortOrder).isEqualTo(2048L)
        assertThat(entity.createdAt).isEqualTo(entity.updatedAt)
        assertThat(isoMillis.matches(entity.createdAt)).isTrue()
        assertThat(entity.plannedFor).isEqualTo(logicalTodayKey())
        assertThat(entity.editedAt).isNull()
        assertThat(entity.deletedAt).isNull()
        assertThat(uuidShape.matches(entity.id)).isTrue()
        assertThat(id).isEqualTo(entity.id)

        // UUID PK엔 삽입 순서가 없어 gap 슬롯을 upsert 전에 확보해야 한다.
        coVerifyOrder {
            dao.nextSortOrder(null)
            dao.upsert(any())
        }
    }

    @Test
    fun add_subtask_passesParentIdToSortOrderAndEntity() = runTest {
        val entitySlot = slot<TaskEntity>()
        coEvery { dao.nextSortOrder("parent-1") } returns 1024L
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
        // 홈 쿼리는 부모만 필터하지만, 축이 빈 행(planned_for = NULL)을 남기지 않는다.
        assertThat(entitySlot.captured.plannedFor).isEqualTo(logicalTodayKey())
        coVerify(exactly = 1) { dao.nextSortOrder("parent-1") }
    }

    @Test
    fun add_alwaysStoresLowImportanceCode() = runTest {
        // 사용자 생성 행은 항상 LOW(3) — importance 컬럼은 AI/서버가 채우는 값이다.
        val entitySlot = slot<TaskEntity>()
        coEvery { dao.nextSortOrder(any()) } returns 1024L
        coEvery { dao.upsert(capture(entitySlot)) } returns Unit

        repository.add(title = "제목만", estimatedMinutes = null)
        assertThat(entitySlot.captured.importance).isEqualTo(3)

        repository.add(title = "메모까지", estimatedMinutes = 45, memo = "메모")
        assertThat(entitySlot.captured.importance).isEqualTo(3)

        repository.add(title = "하위", estimatedMinutes = null, parentId = "p1")
        assertThat(entitySlot.captured.importance).isEqualTo(3)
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

        // importance 미포함 — 부분 업데이트가 AI/서버가 채운 값을 덮지 않는다.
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
    fun setStatus_stampsUpdatedOnly_inIsoFormat() = runTest {
        val updatedSlot = slot<String>()
        coEvery { dao.setStatus(any(), any(), capture(updatedSlot)) } returns Unit

        repository.setStatus("id1", TaskStatus.DONE)

        coVerify(exactly = 1) { dao.setStatus(id = "id1", status = "done", updatedAt = any()) }
        assertThat(isoMillis.matches(updatedSlot.captured)).isTrue()
    }

    @Test
    fun setStatus_mapsEachStatusToCanonicalCode() = runTest {
        coEvery { dao.setStatus(any(), any(), any()) } returns Unit

        repository.setStatus("a", TaskStatus.ACTIVE)
        repository.setStatus("b", TaskStatus.DONE)
        repository.setStatus("c", TaskStatus.ARCHIVED)

        coVerify(exactly = 1) { dao.setStatus("a", "active", any()) }
        coVerify(exactly = 1) { dao.setStatus("b", "done", any()) }
        coVerify(exactly = 1) { dao.setStatus("c", "archived", any()) }
    }

    /**
     * 되돌리기는 상태와 **배정일을 함께** 오늘로 옮긴다. 지난 날짜에 묶인 채 활성이 되면
     * 홈(오늘 정확 일치)에도 보관함(더 이상 archived 아님)에도 없는 미아가 된다.
     */
    @Test
    fun restore_stampsTodaysPlannedFor_viaTheDedicatedRestoreQuery() = runTest {
        val plannedSlot = slot<String>()
        val updatedSlot = slot<String>()
        coEvery { dao.restore(any(), capture(plannedSlot), capture(updatedSlot)) } returns Unit

        repository.restore("id1")

        coVerify(exactly = 1) { dao.restore(id = "id1", plannedFor = any(), updatedAt = any()) }
        assertThat(plannedSlot.captured).isEqualTo(logicalTodayKey())
        assertThat(isoMillis.matches(updatedSlot.captured)).isTrue()
        coVerify(exactly = 0) { dao.setStatus(any(), any(), any()) }
    }

    /**
     * 보관함 되돌리기는 "오늘 3개" 정원의 **의도된 예외**다 — 하루 리셋이 어제 미완료를 전부
     * 보관함으로 보내므로 여기를 막으면 되살릴 길이 없다. 상한을 걸려면 먼저 오늘 개수를 세야
     * 하니 "아무것도 세지 않는다"가 게이트 부재의 가장 정확한 단언이다.
     */
    @Test
    fun restore_neverCountsTodaysTasks_becauseTheArchiveIsExemptFromTheDailyCap() = runTest {
        coEvery { dao.restore(any(), any(), any()) } returns Unit

        repository.restore("id1")

        coVerify(exactly = 1) { dao.restore(id = "id1", plannedFor = any(), updatedAt = any()) }
        verify(exactly = 0) { dao.observeActive(any()) }
        verify(exactly = 0) { dao.observeDone(any()) }
        coVerify(exactly = 0) { dao.getTasksPlannedFor(any()) }
    }

    @Test
    fun delete_softDeletes_stampsDeletedAndUpdated() = runTest {
        val deletedSlot = slot<String>()
        val updatedSlot = slot<String>()
        coEvery { dao.softDelete(any(), capture(deletedSlot), capture(updatedSlot)) } returns Unit

        repository.delete("id1")

        coVerify(exactly = 1) { dao.softDelete(id = "id1", deletedAt = any(), updatedAt = any()) }
        assertThat(deletedSlot.captured).isEqualTo(updatedSlot.captured)
        assertThat(isoMillis.matches(deletedSlot.captured)).isTrue()
    }

    @Test
    fun observeActiveTasks_mapsEntitiesToDomainWithEmptySubtasks() = runTest {
        every { dao.observeActive(day) } returns flowOf(
            listOf(taskEntity(id = "a", title = "활성", importance = 1, status = "active")),
        )

        val mapped = repository.observeActiveTasks(day).first().single()

        assertThat(mapped.id).isEqualTo("a")
        assertThat(mapped.title).isEqualTo("활성")
        assertThat(mapped.importance).isEqualTo(Importance.HIGH)
        assertThat(mapped.status).isEqualTo(TaskStatus.ACTIVE)
        assertThat(mapped.subtasks).isEmpty()
    }

    @Test
    fun observeDoneTasks_mapsEntitiesToDomain() = runTest {
        every { dao.observeDone(day) } returns flowOf(listOf(taskEntity(id = "d", status = "done")))

        val mapped = repository.observeDoneTasks(day).first().single()

        assertThat(mapped.id).isEqualTo("d")
        assertThat(mapped.status).isEqualTo(TaskStatus.DONE)
    }

    @Test
    fun observeParentStreams_passTheCallersDayThroughToTheDao_unchanged() = runTest {
        // 날짜 축의 주인은 호출자다 — 레포지토리는 자기 시계를 묻지도, 받은 키를 바꾸지도 않는다.
        every { dao.observeActive("2026-01-31") } returns flowOf(emptyList())
        every { dao.observeDone("2026-01-31") } returns flowOf(emptyList())

        repository.observeActiveTasks("2026-01-31").first()
        repository.observeDoneTasks("2026-01-31").first()

        verify(exactly = 1) { dao.observeActive("2026-01-31") }
        verify(exactly = 1) { dao.observeDone("2026-01-31") }
    }

    @Test
    fun observeArchived_mapsEntitiesToDomain() = runTest {
        every { dao.observeArchived() } returns flowOf(listOf(taskEntity(id = "z", status = "archived")))

        val mapped = repository.observeArchived().first().single()

        assertThat(mapped.id).isEqualTo("z")
        assertThat(mapped.status).isEqualTo(TaskStatus.ARCHIVED)
    }

    @Test
    fun observeSubtasks_mapsChildRowsToSubtasks() = runTest {
        every { dao.observeSubtasks() } returns flowOf(
            listOf(
                taskEntity(id = "s1", title = "1단계", status = "done", parentId = "p1"),
                taskEntity(id = "s2", title = "2단계", status = "active", parentId = "p1"),
            ),
        )

        val mapped = repository.observeSubtasks().first()

        assertThat(mapped.map { it.id }).containsExactly("s1", "s2").inOrder()
        assertThat(mapped.first { it.id == "s1" }.isDone).isTrue()
        assertThat(mapped.first { it.id == "s2" }.isDone).isFalse()
        assertThat(mapped.first { it.id == "s1" }.parentId).isEqualTo("p1")
    }

    @Test
    fun lastDayRecord_noPriorActivityDay_returnsNull_withoutFetchingRows() = runTest {
        coEvery { dao.lastRecordDay(day) } returns null

        assertThat(repository.lastDayRecord(day)).isNull()

        coVerify(exactly = 0) { dao.getTasksPlannedFor(any()) }
    }

    @Test
    fun lastDayRecord_thatDaysRowsAllGone_returnsNull() = runTest {
        coEvery { dao.lastRecordDay(day) } returns "2026-07-20"
        coEvery { dao.getTasksPlannedFor("2026-07-20") } returns emptyList()

        assertThat(repository.lastDayRecord(day)).isNull()
    }

    @Test
    fun lastDayRecord_mapsRowsToEntries_preservingDaoOrder() = runTest {
        coEvery { dao.lastRecordDay(day) } returns "2026-07-20"
        coEvery { dao.getTasksPlannedFor("2026-07-20") } returns listOf(
            taskEntity(id = "r1", title = "장보기", status = "done"),
            taskEntity(id = "r2", title = "설거지", status = "active"),
        )

        val record = repository.lastDayRecord(day)!!

        assertThat(record.day).isEqualTo(LocalDate.of(2026, 7, 20))
        assertThat(record.entries.map { it.id }).containsExactly("r1", "r2").inOrder()
        assertThat(record.entries.map { it.title }).containsExactly("장보기", "설거지").inOrder()
        assertThat(record.entries.first { it.id == "r1" }.isDone).isTrue()
        assertThat(record.entries.first { it.id == "r2" }.isDone).isFalse()
    }

    @Test
    fun lastDayRecord_unparseableDayKey_degradesToNull() = runTest {
        // 이 컬럼의 writer가 이 피처뿐이라 실제로는 늘 'YYYY-MM-DD'지만, 파싱 실패로 화면을 죽이지 않는다.
        coEvery { dao.lastRecordDay(day) } returns "어제"
        coEvery { dao.getTasksPlannedFor("어제") } returns listOf(taskEntity(id = "r1"))

        assertThat(repository.lastDayRecord(day)).isNull()
    }

    @Test
    fun archiveStaleActive_passesDayThrough_stampsUpdatedOnly() = runTest {
        val updatedSlot = slot<String>()
        coEvery { dao.archiveStaleActive(today = day, updatedAt = capture(updatedSlot)) } returns Unit

        repository.archiveStaleActive(day)

        coVerify(exactly = 1) { dao.archiveStaleActive(today = day, updatedAt = any()) }
        assertThat(isoMillis.matches(updatedSlot.captured)).isTrue()
    }

    @Test
    fun staleActive_attachesSubtasksToTheirParents() = runTest {
        coEvery { dao.getStaleActive(day) } returns listOf(
            taskEntity(id = "p1", estimatedMinutes = 45),
            taskEntity(id = "p2"),
        )
        every { dao.observeSubtasks() } returns flowOf(
            listOf(
                taskEntity(id = "s1", parentId = "p1", status = "done"),
                taskEntity(id = "s2", parentId = "p1"),
                taskEntity(id = "s3", parentId = "other"),
            ),
        )

        val stale = repository.staleActive(day)

        assertThat(stale.map { it.id }).containsExactly("p1", "p2").inOrder()
        assertThat(stale.first().subtasks.map { it.id }).containsExactly("s1", "s2").inOrder()
        assertThat(stale.last().subtasks).isEmpty()
        // 크기는 DB 원본 — 렌더 시 파생되는 "남은 시간"이 아니다.
        assertThat(stale.first().estimatedMinutes).isEqualTo(45)
    }

    @Test
    fun staleActive_noStaleRows_skipsTheSubtaskRead() = runTest {
        coEvery { dao.getStaleActive(day) } returns emptyList()

        assertThat(repository.staleActive(day)).isEmpty()

        verify(exactly = 0) { dao.observeSubtasks() }
    }

    @Test
    fun add_topLevel_logsTaskCreatedAsManual_withoutTheTitleItself() = runTest {
        coEvery { dao.nextSortOrder(any()) } returns 1024L
        val entitySlot = slot<TaskEntity>()
        coEvery { dao.upsert(capture(entitySlot)) } returns Unit

        repository.add(title = "우유 사기", estimatedMinutes = 25, parentId = null, memo = null)

        val params = analytics.single("task_created")
        assertThat(params["task_id"]).isEqualTo(entitySlot.captured.id)
        assertThat(params["source"]).isEqualTo("manual")
        assertThat(params["parent_id"]).isNull()
        assertThat(params["size_at_creation"]).isEqualTo(25)
        assertThat(params["title_length"]).isEqualTo("우유 사기".length)
        assertThat(params["onboarding"]).isEqualTo(false)
        // 제목 원문은 어떤 파라미터로도 나가지 않는다.
        assertThat(params.values).doesNotContain("우유 사기")
    }

    @Test
    fun add_child_logsTaskCreatedAsSubtask_carryingTheParent() = runTest {
        coEvery { dao.nextSortOrder(any()) } returns 1024L
        coEvery { dao.upsert(any()) } returns Unit

        repository.add(title = "1단계", estimatedMinutes = null, parentId = "p1", memo = null)

        val params = analytics.single("task_created")
        assertThat(params["source"]).isEqualTo("subtask")
        assertThat(params["parent_id"]).isEqualTo("p1")
        assertThat(params["size_at_creation"]).isNull()
    }

    @Test
    fun add_upsertFails_logsNothing() = runTest {
        coEvery { dao.nextSortOrder(any()) } returns 1024L
        coEvery { dao.upsert(any()) } throws IllegalStateException("db down")

        runCatching { repository.add(title = "x", estimatedMinutes = null) }

        assertThat(analytics.events).isEmpty()
    }
}
