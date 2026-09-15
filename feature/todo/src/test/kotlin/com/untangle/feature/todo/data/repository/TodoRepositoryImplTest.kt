package com.untangle.feature.todo.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.todo.RecordingAnalyticsHelper
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.taskEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

class TodoRepositoryImplTest {

    private val dao = mockk<TaskDao>(relaxUnitFun = true)
    private val userPreferences = mockk<UserPreferencesDataSource>(relaxed = true)
    private val analytics = RecordingAnalyticsHelper()

    /** 04:00 = 논리적 하루의 시작이라, 그 경계 순간 자체가 아니면 오늘의 04:00은 이미 지난 시각이다. */
    private val dayStart = LocalDateTime.of(2026, 9, 9, 4, 0)

    private fun repositoryAt(nowLocal: LocalDateTime) =
        TodoRepositoryImpl(dao, userPreferences, analytics, Clock.fixed(nowLocal.toInstant(ZoneOffset.UTC), ZoneOffset.UTC))

    private val repository = repositoryAt(dayStart)

    private val isoMillis = Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$""")

    private val uuidShape = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""")

    private val today = "2026-09-09"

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
        assertThat(entity.plannedFor).isEqualTo(logicalTodayKey())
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
        coVerify(exactly = 1) { dao.nextSortOrder("parent-1") }
    }

    @Test
    fun add_alwaysStoresLowImportanceCode() = runTest {
        // 우선순위 UI가 은퇴해 호출부가 중요도를 전달할 수 없다 — 컬럼은 AI·서버가 채우는 값으로 남는다.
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

        val saved = repository.setRemindAt("id1", LocalTime.of(3, 59))

        assertThat(saved).isTrue()
        coVerify(exactly = 1) { dao.setRemindAt("id1", "2026-09-10T03:59:00.000Z", any()) }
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
    fun setRemindAt_beforeDayStartHour_savesNextCalendarDate() = runTest {
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val saved = repository.setRemindAt("id1", LocalTime.of(3, 59))

        assertThat(saved).isTrue()
        coVerify(exactly = 1) { dao.setRemindAt("id1", "2026-09-10T03:59:00.000Z", any()) }
    }

    @Test
    fun setRemindAt_atDayStartHour_savesSameCalendarDate() = runTest {
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val saved = repository.setRemindAt("id1", LocalTime.of(4, 0))

        assertThat(saved).isTrue()
        coVerify(exactly = 1) { dao.setRemindAt("id1", "2026-09-09T04:00:00.000Z", any()) }
    }

    @Test
    fun setRemindAt_pastTime_returnsFalse_andNeverWrites() = runTest {
        val repository = repositoryAt(LocalDateTime.of(2026, 9, 9, 10, 0))

        val saved = repository.setRemindAt("id1", LocalTime.of(9, 0))

        assertThat(saved).isFalse()
        coVerify(exactly = 0) { dao.setRemindAt(any(), any(), any()) }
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
     * 되돌리기는 [TaskDao.setStatus]가 아니라 전용 [TaskDao.restore]로 간다 — 상태와 함께 **배정일을
     * 오늘로 다시 찍어야** 하기 때문이다. 지난 날짜에 묶인 채 활성이 되면 홈(오늘 정확 일치)에도
     * 보관함(더 이상 archived 아님)에도 없는 미아가 된다.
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
        // 상태만 뒤집는 경로로 새지 않는다 — 그 구멍이 미아 버그였다.
        coVerify(exactly = 0) { dao.setStatus(any(), any(), any()) }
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
    fun observeHomeTasks_mapsBothStatusBlocksToDomain_withEmptySubtasks() = runTest {
        every { dao.observeHome(today) } returns flowOf(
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
    fun observeHomeTasks_queriesTheLogicalToday_notTheCalendarDate() = runTest {
        // 딱 이 키로만 스텁했으므로 레포지토리가 다른 값을 넘기면 mockk가 스텁 없음으로 실패한다.
        every { dao.observeHome("2026-01-30") } returns flowOf(emptyList())

        repositoryAt(LocalDateTime.of(2026, 1, 31, 3, 59)).observeHomeTasks().first()

        verify(exactly = 1) { dao.observeHome("2026-01-30") }
        // 홈이 분리 쿼리로 새면 두 스트림 레이스가 그대로 돌아온다(둘은 chat 소비처용으로만 남아 있다).
        verify(exactly = 0) { dao.observeActive(any()) }
        verify(exactly = 0) { dao.observeDone(any()) }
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
    fun lastDayTodos_noPriorActivityDay_returnsEmptyList_withoutFetchingRows() = runTest {
        // 딱 오늘 키로만 스텁했다 — 기준일이 틀리면 오늘 기록이 회고로 새어 들어온다.
        coEvery { dao.lastRecordDay(today) } returns null

        assertThat(repository.lastDayTodos()).isEmpty()

        coVerify(exactly = 0) { dao.getTasksPlannedFor(any()) }
    }

    @Test
    fun lastDayTodos_thatDaysRowsAllGone_returnsEmptyList() = runTest {
        coEvery { dao.lastRecordDay(today) } returns "2026-07-20"
        coEvery { dao.getTasksPlannedFor("2026-07-20") } returns emptyList()

        assertThat(repository.lastDayTodos()).isEmpty()
    }

    @Test
    fun lastDayTodos_mapsRowsToDomain_preservingDaoOrder() = runTest {
        coEvery { dao.lastRecordDay(today) } returns "2026-07-20"
        coEvery { dao.getTasksPlannedFor("2026-07-20") } returns listOf(
            taskEntity(id = "r1", title = "장보기", status = "done"),
            taskEntity(id = "r2", title = "설거지", status = "active"),
        )

        val result = repository.lastDayTodos()

        assertThat(result.map { it.title }).containsExactly("장보기", "설거지").inOrder()
        assertThat(result.first { it.title == "장보기" }.status).isEqualTo(TaskStatus.DONE)
        assertThat(result.first { it.title == "설거지" }.status).isEqualTo(TaskStatus.ACTIVE)
    }

    @Test
    fun archiveStaleActive_usesTheLogicalToday_stampsUpdatedOnly() = runTest {
        val updatedSlot = slot<String>()
        coEvery { dao.getStaleActive(today) } returns emptyList()
        coEvery { dao.archiveStaleActive(today = today, updatedAt = capture(updatedSlot)) } returns Unit

        repository.archiveStaleActive()

        coVerify(exactly = 1) { dao.archiveStaleActive(today = today, updatedAt = any()) }
        assertThat(isoMillis.matches(updatedSlot.captured)).isTrue()
    }

    @Test
    fun archiveStaleActive_readsTheRowsBeforeArchivingThem() = runTest {
        coEvery { dao.getStaleActive(today) } returns emptyList()

        repository.archiveStaleActive()

        // 보관 뒤에 읽으면 대상이 이미 archived라 조회 결과가 비고, 미룸이 통째로 기록되지 않는다.
        coVerifyOrder {
            dao.getStaleActive(today)
            dao.archiveStaleActive(today = today, updatedAt = any())
        }
    }

    @Test
    fun archiveStaleActive_returnsTheRowsWithTheirOwnSubtasks() = runTest {
        coEvery { dao.getStaleActive(today) } returns listOf(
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

        val stale = repository.archiveStaleActive()

        assertThat(stale.map { it.id }).containsExactly("p1", "p2").inOrder()
        assertThat(stale.first().subtasks.map { it.id }).containsExactly("s1", "s2").inOrder()
        // 다른 부모의 자식이 섞이면 "쪼갠 정도"가 부풀려진 채 이벤트로 나간다.
        assertThat(stale.last().subtasks).isEmpty()
        // 크기는 DB 원본 그대로 — 카드가 그리는 남은 시간이 아니다.
        assertThat(stale.first().estimatedMinutes).isEqualTo(45)
    }

    @Test
    fun archiveStaleActive_noStaleRows_skipsTheSubtaskRead() = runTest {
        coEvery { dao.getStaleActive(today) } returns emptyList()

        assertThat(repository.archiveStaleActive()).isEmpty()

        verify(exactly = 0) { dao.observeSubtasks() }
    }

    @Test
    fun archiveStaleActive_readingTheRowsFails_stillArchives_andReturnsEmpty() = runTest {
        coEvery { dao.getStaleActive(today) } throws IllegalStateException("db down")

        // 로그를 못 남기는 것보다 리셋을 못 끝내는 쪽이 훨씬 나쁘다.
        assertThat(repository.archiveStaleActive()).isEmpty()

        coVerify(exactly = 1) { dao.archiveStaleActive(today = today, updatedAt = any()) }
    }

    @Test
    fun wasRevisitShownToday_isTrueOnlyWhenTheMarkerIsTheLogicalToday() = runTest {
        every { userPreferences.lastRevisitDay } returns flowOf(today)
        assertThat(repository.wasRevisitShownToday()).isTrue()

        every { userPreferences.lastRevisitDay } returns flowOf("2026-09-08")
        assertThat(repository.wasRevisitShownToday()).isFalse()

        every { userPreferences.lastRevisitDay } returns flowOf(null)
        assertThat(repository.wasRevisitShownToday()).isFalse()
    }

    @Test
    fun wasRevisitShownToday_readsTheMarkerAsAOneShotSnapshot() = runTest {
        // 끝나지 않는 스트림(실제 DataStore가 그렇다)이어도 판정이 곧바로 반환돼야 한다.
        every { userPreferences.lastRevisitDay } returns MutableStateFlow("2026-09-08")

        assertThat(repository.wasRevisitShownToday()).isFalse()
    }

    @Test
    fun markRevisitShownToday_recordsTheSameDayTheArchiveUsed() = runTest {
        coEvery { dao.getStaleActive(today) } returns emptyList()

        repository.archiveStaleActive()
        repository.markRevisitShownToday()

        coVerify(exactly = 1) { dao.archiveStaleActive(today = today, updatedAt = any()) }
        coVerify(exactly = 1) { userPreferences.setLastRevisitDay(today) }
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
        // 홈·상세 시트는 강제 온보딩 구간 밖이다 — 활성화 분자가 이 값으로 걸러진다.
        assertThat(params["onboarding"]).isEqualTo(false)
        // 제목 원문은 어떤 키로도 나가지 않는다.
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
