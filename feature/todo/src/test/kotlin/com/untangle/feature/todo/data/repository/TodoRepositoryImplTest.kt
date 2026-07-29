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

/**
 * [TodoRepositoryImpl] — the thin, offline-only [TaskDao] wrapper (#108) that owns the #95 write-side
 * contract: UUID id generation, the pinned UTC ISO-8601-ms timestamp stamping, the `sort_order` gap
 * claim (before upsert) and soft delete, plus the Entity↔domain read mapping. [TaskDao] is a mockk;
 * the assembled [TaskEntity] is captured with `slot` and the non-deterministic UUID/timestamps are
 * asserted at the shape level.
 *
 * #138 pins two more things here: `add` always stores the **LOW** importance code (우선순위 UI가
 * 은퇴해 호출부가 값을 전달할 수 없다) and the new narrow `updateTitle` seam stamps the same
 * edited/updated pair as any other content edit.
 *
 * #141로 두 가지가 더해졌다: 쓰기 시 `planned_for`(논리적 오늘) 스탬프와, 홈 읽기 스트림의 **day
 * 통과**(레포지토리가 자기 날짜를 끼워 넣지 않고 받은 키를 DAO에 그대로 넘기는지). 표시 이력 prefs는
 * [UserPreferencesDataSource]가 들고 있는데 여기 테스트가 지나는 경로들은 읽지 않으므로 relaxed
 * mock으로 충분하다(feature:chat `ChatRepositoryImplTest` 선례).
 */
class TodoRepositoryImplTest {

    private val dao = mockk<TaskDao>(relaxUnitFun = true)
    private val userPreferences = mockk<UserPreferencesDataSource>(relaxed = true)
    private val analytics = RecordingAnalyticsHelper()
    private val repository = TodoRepositoryImpl(dao, userPreferences, analytics)

    /** The pinned UTC ISO-8601-ms format (`yyyy-MM-dd'T'HH:mm:ss.SSS'Z'`, 24 chars). */
    private val isoMillis = Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$""")

    /** UUID v4 string shape from `UUID.randomUUID().toString()` (lowercase hex, 8-4-4-4-12). */
    private val uuidShape = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""")

    /** An arbitrary logical-day key the caller supplies to the home read streams (#141). */
    private val day = "2026-07-21"

    // ---- add ----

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
        // status is ALWAYS ACTIVE ("active") on insert.
        assertThat(entity.status).isEqualTo("active")
        // importance is fixed to LOW (#138) and mapped through the ACL toCode(): LOW -> 3.
        assertThat(entity.importance).isEqualTo(3)
        assertThat(entity.title).isEqualTo("우유 사기")
        assertThat(entity.memo).isEqualTo("메모")
        assertThat(entity.estimatedMinutes).isEqualTo(25)
        assertThat(entity.parentId).isNull()
        // sort_order comes from the DAO gap helper (claimed for this insert).
        assertThat(entity.sortOrder).isEqualTo(2048L)
        // createdAt == updatedAt (single `now`), both in the pinned ISO-8601-ms format.
        assertThat(entity.createdAt).isEqualTo(entity.updatedAt)
        assertThat(isoMillis.matches(entity.createdAt)).isTrue()
        // 배정일 = 논리적 오늘(새벽 4시 경계, #141) — 새 할 일은 오늘 홈에 떠야 한다.
        assertThat(entity.plannedFor).isEqualTo(logicalTodayKey())
        // A fresh insert is not a content edit, not a delete.
        assertThat(entity.editedAt).isNull()
        assertThat(entity.deletedAt).isNull()
        // id is a freshly generated UUID, returned to the caller.
        assertThat(uuidShape.matches(entity.id)).isTrue()
        assertThat(id).isEqualTo(entity.id)

        // The gap slot is claimed BEFORE the row is upserted (UUID PK carries no insertion order).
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
        // 하위작업도 오늘로 스탬프한다 — 홈 쿼리는 부모만 필터해 동작엔 영향이 없지만, 축이 비어
        // 있는 행(planned_for = NULL)을 남기지 않기 위해서다(#141).
        assertThat(entitySlot.captured.plannedFor).isEqualTo(logicalTodayKey())
        coVerify(exactly = 1) { dao.nextSortOrder("parent-1") }
    }

    @Test
    fun add_alwaysStoresLowImportanceCode() = runTest {
        // #138: 우선순위 UI가 은퇴해 호출부가 중요도를 전달할 수 없다 — every user-created row is
        // written with the LOW code (3). The column stays for AI/서버가 채우는 값.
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

    // ---- updateDetails ----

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

        // #138: importance is NOT part of the update — the stored code survives a detail edit.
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
        // A user content edit stamps BOTH edited_at (the AI "locked" marker) and updated_at.
        assertThat(editedSlot.captured).isEqualTo(updatedSlot.captured)
        assertThat(isoMillis.matches(editedSlot.captured)).isTrue()
    }

    // ---- updateTitle (#138 하위작업 인라인 제목 편집) ----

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
        // Same single `now` for both stamps, in the pinned UTC ISO-8601-ms format.
        assertThat(editedSlot.captured).isEqualTo(updatedSlot.captured)
        assertThat(isoMillis.matches(editedSlot.captured)).isTrue()
        // The narrow seam never touches the wider detail update.
        coVerify(exactly = 0) { dao.updateDetails(any(), any(), any(), any(), any(), any()) }
    }

    // ---- setStatus ----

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

    // ---- restore (보관함 되돌리기, #141) ----

    /**
     * 되돌리기는 [TaskDao.setStatus] 가 아니라 전용 [TaskDao.restore] 로 간다 — 상태와 함께 **배정일을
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
        // 배정일 = 논리적 오늘(04:00 경계). 규칙을 다시 구현하지 않고 실제 함수와 대조한다.
        assertThat(plannedSlot.captured).isEqualTo(logicalTodayKey())
        // 라이프사이클 전환이라 시각은 updated_at 하나만(핀 포맷) — edited_at 은 쿼리가 건드리지 않는다.
        assertThat(isoMillis.matches(updatedSlot.captured)).isTrue()
        // 상태만 뒤집는 경로로 새지 않는다(이 구멍이 정확히 이번 버그였다).
        coVerify(exactly = 0) { dao.setStatus(any(), any(), any()) }
    }

    /**
     * **"오늘 3개" 정원의 예외를 구조로 고정한다** — 되돌리기 경로에는 상한 게이트가 **없다**.
     *
     * 하루 리셋(#141)이 어제 미완료를 전부 보관함으로 보내므로 되돌리기가 그것을 되살리는 주
     * 경로고, 여기를 막으면 "어제 못 한 일을 오늘 다시 하려는데 자리가 없다"는 막다른 길이 생긴다.
     * 상한을 걸려면 먼저 오늘 개수를 세야 하니, **아무것도 세지 않는다**가 가장 정확한 단언이다 —
     * 나중에 누가 게이트를 끼워 넣으면 여기서 먼저 걸린다.
     */
    @Test
    fun restore_neverCountsTodaysTasks_becauseTheArchiveIsExemptFromTheDailyCap() = runTest {
        coEvery { dao.restore(any(), any(), any()) } returns Unit

        repository.restore("id1")

        // 되돌리기는 조건 없이 그대로 나간다.
        coVerify(exactly = 1) { dao.restore(id = "id1", plannedFor = any(), updatedAt = any()) }
        // 오늘 개수를 알 수 있는 경로를 하나도 읽지 않는다.
        verify(exactly = 0) { dao.observeActive(any()) }
        verify(exactly = 0) { dao.observeDone(any()) }
        coVerify(exactly = 0) { dao.getTasksPlannedFor(any()) }
    }

    // ---- delete (soft delete) ----

    @Test
    fun delete_softDeletes_stampsDeletedAndUpdated() = runTest {
        val deletedSlot = slot<String>()
        val updatedSlot = slot<String>()
        coEvery { dao.softDelete(any(), capture(deletedSlot), capture(updatedSlot)) } returns Unit

        repository.delete("id1")

        // delete() is a soft delete via TaskDao.softDelete — never a hard DELETE.
        coVerify(exactly = 1) { dao.softDelete(id = "id1", deletedAt = any(), updatedAt = any()) }
        assertThat(deletedSlot.captured).isEqualTo(updatedSlot.captured)
        assertThat(isoMillis.matches(deletedSlot.captured)).isTrue()
    }

    // ---- read mapping (Entity -> domain) ----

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
        // 날짜 축의 주인은 호출자(UseCase의 logicalTodayKey)다 — 레포지토리는 자기 시계를 묻지도,
        // 받은 키를 바꾸지도 않는다(#141). 딱 이 키로만 스텁했으므로 다른 값이 넘어가면 mockk가
        // 스텁 없음으로 실패한다.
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
        assertThat(mapped.first { it.id == "s1" }.isDone).isTrue() // status = done
        assertThat(mapped.first { it.id == "s2" }.isDone).isFalse() // status = active
        assertThat(mapped.first { it.id == "s1" }.parentId).isEqualTo("p1")
    }

    // ---- Revisit (#141) ----

    @Test
    fun lastDayRecord_noPriorActivityDay_returnsNull_withoutFetchingRows() = runTest {
        // 첫 사용(오늘 이전 활동일 자체가 없음) → Skip. 날짜가 없으면 행 조회까지 가지 않는다.
        coEvery { dao.lastRecordDay(day) } returns null

        assertThat(repository.lastDayRecord(day)).isNull()

        coVerify(exactly = 0) { dao.getTasksPlannedFor(any()) }
    }

    @Test
    fun lastDayRecord_thatDaysRowsAllGone_returnsNull() = runTest {
        // 마지막 활동일은 있는데 그 날 행이 전부 사라졌다(삭제 등) → 보여줄 게 없으니 Skip.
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

        // 저장 포맷(String) → 도메인(LocalDate) 경계는 여기서 끝난다.
        assertThat(record.day).isEqualTo(LocalDate.of(2026, 7, 20))
        assertThat(record.entries.map { it.id }).containsExactly("r1", "r2").inOrder()
        assertThat(record.entries.map { it.title }).containsExactly("장보기", "설거지").inOrder()
        assertThat(record.entries.first { it.id == "r1" }.isDone).isTrue() // status = done
        assertThat(record.entries.first { it.id == "r2" }.isDone).isFalse()
    }

    @Test
    fun lastDayRecord_unparseableDayKey_degradesToNull() = runTest {
        // 이 컬럼의 유일한 writer가 이 피처라 실제로는 늘 'YYYY-MM-DD'지만, 파싱 실패로 화면을
        // 죽이지는 않는다 — 매퍼의 방어적 degrade와 같은 결로 Skip.
        coEvery { dao.lastRecordDay(day) } returns "어제"
        coEvery { dao.getTasksPlannedFor("어제") } returns listOf(taskEntity(id = "r1"))

        assertThat(repository.lastDayRecord(day)).isNull()
    }

    @Test
    fun archiveStaleActive_passesDayThrough_stampsUpdatedOnly() = runTest {
        val updatedSlot = slot<String>()
        coEvery { dao.archiveStaleActive(today = day, updatedAt = capture(updatedSlot)) } returns Unit

        repository.archiveStaleActive(day)

        // 상태 변경(보관)이라 updated_at만 갱신 — edited_at(AI locked 마커)은 건드리지 않는다.
        coVerify(exactly = 1) { dao.archiveStaleActive(today = day, updatedAt = any()) }
        assertThat(isoMillis.matches(updatedSlot.captured)).isTrue()
    }

    // ---- staleActive: 리셋 대상 선행 조회 (#191) ------------------------------------------------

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
        // 다른 부모의 자식이 섞이면 "쪼갠 정도"가 부풀려진 채 이벤트로 나간다.
        assertThat(stale.last().subtasks).isEmpty()
        // 크기는 DB 원본 그대로 — 남은 시간(#189, 렌더 시 파생)이 아니다.
        assertThat(stale.first().estimatedMinutes).isEqualTo(45)
    }

    @Test
    fun staleActive_noStaleRows_skipsTheSubtaskRead() = runTest {
        coEvery { dao.getStaleActive(day) } returns emptyList()

        assertThat(repository.staleActive(day)).isEmpty()

        // 리셋할 게 없는 날(대부분의 진입)에 전체 하위 스캔을 태우지 않는다.
        verify(exactly = 0) { dao.observeSubtasks() }
    }

    // ---- task_created (#191) --------------------------------------------------------------------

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
        // 제목 원문은 어떤 키로도 나가지 않는다(프라이버시 + GA4 100자 제한).
        assertThat(params.values).doesNotContain("우유 사기")
    }

    @Test
    fun add_child_logsTaskCreatedAsSubtask_carryingTheParent() = runTest {
        coEvery { dao.nextSortOrder(any()) } returns 1024L
        coEvery { dao.upsert(any()) } returns Unit

        repository.add(title = "1단계", estimatedMinutes = null, parentId = "p1", memo = null)

        val params = analytics.single("task_created")
        // 두 생성 경로를 가르는 사실은 parentId뿐이다.
        assertThat(params["source"]).isEqualTo("subtask")
        assertThat(params["parent_id"]).isEqualTo("p1")
        assertThat(params["size_at_creation"]).isNull()
    }

    @Test
    fun add_upsertFails_logsNothing() = runTest {
        coEvery { dao.nextSortOrder(any()) } returns 1024L
        coEvery { dao.upsert(any()) } throws IllegalStateException("db down")

        runCatching { repository.add(title = "x", estimatedMinutes = null) }

        // 저장되지 않은 할 일이 생성된 것으로 집계되면 안 된다.
        assertThat(analytics.events).isEmpty()
    }
}
