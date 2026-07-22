package com.untangle.feature.todo.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.taskEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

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
 */
class TodoRepositoryImplTest {

    private val dao = mockk<TaskDao>(relaxUnitFun = true)
    private val repository = TodoRepositoryImpl(dao)

    /** The pinned UTC ISO-8601-ms format (`yyyy-MM-dd'T'HH:mm:ss.SSS'Z'`, 24 chars). */
    private val isoMillis = Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$""")

    /** UUID v4 string shape from `UUID.randomUUID().toString()` (lowercase hex, 8-4-4-4-12). */
    private val uuidShape = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""")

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
        every { dao.observeActive() } returns flowOf(
            listOf(taskEntity(id = "a", title = "활성", importance = 1, status = "active")),
        )

        val mapped = repository.observeActiveTasks().first().single()

        assertThat(mapped.id).isEqualTo("a")
        assertThat(mapped.title).isEqualTo("활성")
        assertThat(mapped.importance).isEqualTo(Importance.HIGH)
        assertThat(mapped.status).isEqualTo(TaskStatus.ACTIVE)
        assertThat(mapped.subtasks).isEmpty()
    }

    @Test
    fun observeDoneTasks_mapsEntitiesToDomain() = runTest {
        every { dao.observeDone() } returns flowOf(listOf(taskEntity(id = "d", status = "done")))

        val mapped = repository.observeDoneTasks().first().single()

        assertThat(mapped.id).isEqualTo("d")
        assertThat(mapped.status).isEqualTo(TaskStatus.DONE)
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
}
