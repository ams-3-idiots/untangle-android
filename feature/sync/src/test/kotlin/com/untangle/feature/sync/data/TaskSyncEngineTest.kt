package com.untangle.feature.sync.data

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.dao.TaskSyncStateDao
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.FocusRecordUploadStateDao
import com.untangle.core.database.model.FocusRecordEntity
import com.untangle.core.database.model.FocusRecordUploadStateEntity
import com.untangle.core.database.model.MeasurementStatus
import com.untangle.core.database.model.PlannedTimeRefetchRelease
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.model.TaskSyncStateEntity
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.sync.data.remote.datasource.TaskSyncRemoteDataSource
import com.untangle.feature.sync.data.remote.dto.TaskCreatedResponse
import com.untangle.feature.sync.data.remote.dto.TaskDeletedResponse
import com.untangle.feature.sync.data.remote.dto.TaskDto
import com.untangle.feature.sync.data.remote.dto.TaskIdDto
import com.untangle.feature.sync.data.remote.dto.TaskIdsResponse
import com.untangle.feature.sync.data.remote.dto.TaskUpsertRequest
import io.mockk.Ordering
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Before
import org.junit.Test

class TaskSyncEngineTest {

    private val taskDao = mockk<TaskDao>(relaxed = true)
    private val syncStateDao = mockk<TaskSyncStateDao>(relaxed = true)
    private val focusRecordDao = mockk<FocusRecordDao>(relaxed = true)
    private val focusUploadStateDao = mockk<FocusRecordUploadStateDao>(relaxed = true)
    private val remote = mockk<TaskSyncRemoteDataSource>(relaxed = true)
    private lateinit var engine: TaskSyncEngine

    @Before
    fun setUp() {
        engine = TaskSyncEngine(
            taskDao,
            syncStateDao,
            focusRecordDao,
            focusUploadStateDao,
            remote,
            Json { ignoreUnknownKeys = true },
        )
        coEvery { remote.taskIds(any(), any()) } returns TaskIdsResponse(emptyList(), null)
        coEvery { taskDao.getAllIds() } returns emptyList()
        coEvery { taskDao.getPendingSync(any()) } returns emptyList()
        coEvery { taskDao.refetchMarkIds() } returns emptyList()
        coEvery { syncStateDao.getAll() } returns emptyList()
        coEvery { syncStateDao.get(any()) } returns null
        coEvery { taskDao.getTaskIncludingDeleted(any()) } returns null
        coEvery { focusRecordDao.getPendingUpload(any()) } returns emptyList()
    }

    @Test
    fun serverValues_areNotAppliedToRowsWithUnsentLocalEdits() = runTest {
        serverHas(TaskIdDto(id = ID, revision = 7))
        coEvery { taskDao.getAllIds() } returns listOf(ID)
        coEvery { syncStateDao.getAll() } returns listOf(state(ID, revision = 2, synced = OLD))
        coEvery { taskDao.getPendingSync(TaskSyncEngine.NO_LIMIT) } returns listOf(row(ID, updatedAt = NOW))
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(serverRow(ID, title = "서버가 바꾼 제목"))

        engine.runOnce()

        // 아직 올리지 못한 기기 변경이 조용히 사라지면, 오프라인에서 적은 할 일이 연결되는 순간
        // 지워지는 것과 같다.
        coVerify(exactly = 0) { taskDao.upsert(any()) }
    }

    @Test
    fun parentsAreWrittenBeforeChildrenSoTheSelfReferencingForeignKeyHolds() = runTest {
        serverHas(TaskIdDto(id = CHILD, revision = 1), TaskIdDto(id = ID, revision = 1))
        coEvery { remote.batchRead(any()) } returns listOf(serverRow(CHILD, parentId = ID), serverRow(ID))

        engine.runOnce()

        val written = mutableListOf<TaskEntity>()
        coVerify { taskDao.upsert(capture(written)) }
        assertThat(written.map { it.id }).containsExactly(ID, CHILD).inOrder()
    }

    @Test
    fun aParentMissingFromBothPlacesIsFetchedWithOneMoreBatchRead() = runTest {
        serverHas(TaskIdDto(id = CHILD, revision = 1))
        coEvery { remote.batchRead(listOf(CHILD)) } returns listOf(serverRow(CHILD, parentId = ID))
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(serverRow(ID))

        engine.runOnce()

        coVerify(exactly = 1) { remote.batchRead(listOf(ID)) }
        val written = mutableListOf<TaskEntity>()
        coVerify { taskDao.upsert(capture(written)) }
        assertThat(written.map { it.id }).containsExactly(ID, CHILD).inOrder()
    }

    @Test
    fun idsTheServerNeverMentionsAreNotDeletedFromTheDevice() = runTest {
        serverHas()
        coEvery { taskDao.getAllIds() } returns listOf(ID, CHILD)

        engine.runOnce()

        // 서버 목록에 없는 로컬 행에는 아직 올리지 않은 행이 있다.
        coVerify(exactly = 0) { taskDao.softDeleteWithSubtasks(any(), any(), any()) }
        coVerify(exactly = 0) { taskDao.deleteAll() }
    }

    @Test
    fun anIdMissingFromTheBatchReadResponseIsNotDeletedEither() = runTest {
        serverHas(TaskIdDto(id = ID, revision = 5))
        coEvery { remote.batchRead(listOf(ID)) } returns emptyList()

        engine.runOnce()

        // 없는 id 와 다른 사용자의 id 를 구별할 수 없다.
        coVerify(exactly = 0) { taskDao.softDeleteWithSubtasks(any(), any(), any()) }
        coVerify(exactly = 0) { taskDao.upsert(any()) }
    }

    @Test
    fun serverFocusedSecondsReplacesTheDeviceValueInsteadOfBeingAddedToIt() = runTest {
        serverHas(TaskIdDto(id = ID, revision = 3))
        coEvery { taskDao.getAllIds() } returns listOf(ID)
        coEvery { taskDao.getTaskIncludingDeleted(ID) } returns row(ID, focusedSeconds = 300)
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(serverRow(ID, focusedSeconds = 540))

        engine.runOnce()

        val written = slot<TaskEntity>()
        coVerify { taskDao.upsert(capture(written)) }
        // 더하면 같은 시간이 두 번 쌓인다.
        assertThat(written.captured.focusedSeconds).isEqualTo(540)
    }

    @Test
    fun aRevisionConflictHoldsThatRowRefreshesOnlyItsRevisionAndLetsTheNextRowThrough() = runTest {
        pendingForUpload(row(ID, updatedAt = NOW), row(SECOND, updatedAt = NOW))
        coEvery { syncStateDao.getAll() } returns listOf(state(ID, 1), state(SECOND, 1))
        coEvery { remote.patchTask(ID, 1, any()) } throws httpError(412)
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(serverRow(ID, revision = 9))
        coEvery { remote.patchTask(SECOND, 1, any()) } returns serverRow(SECOND, revision = 2)

        val result = engine.runOnce()

        // 충돌한 행 하나가 그 실행을 멈추지 않는다.
        coVerify(exactly = 1) { remote.patchTask(SECOND, 1, any()) }
        assertThat((result as SyncRunResult.Completed).held).isEqualTo(1)

        val states = mutableListOf<TaskSyncStateEntity>()
        coVerify { syncStateDao.upsert(capture(states)) }
        val conflicted = states.last { it.taskId == ID }
        // 새 revision 은 받아 적되 전송 스탬프는 옮기지 않는다 — 그 행은 미전송으로 남아 다음
        // 실행에서 같은 기기 값이 새 revision 으로 다시 나간다.
        assertThat(conflicted.lastServerRevision).isEqualTo(9)
        assertThat(conflicted.syncedUpdatedAt).isNull()
        coVerify(exactly = 0) { taskDao.upsert(any()) }
    }

    @Test
    fun aLostCreateResponseIsAdoptedByRevisionInsteadOfCreatingASecondRow() = runTest {
        pendingForUpload(row(ID, updatedAt = NOW))
        coEvery { remote.createTask(any()) } throws httpError(409, ALREADY_EXISTS_BODY)
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(serverRow(ID, revision = 4))
        coEvery { remote.patchTask(ID, 4, any()) } returns serverRow(ID, revision = 5)

        engine.runOnce()

        // 새 UUID 로 우회하면 같은 데이터가 두 행이 된다.
        coVerify(exactly = 1) { remote.createTask(any()) }
        coVerify(exactly = 1) { remote.patchTask(ID, 4, any()) }
        val states = mutableListOf<TaskSyncStateEntity>()
        coVerify { syncStateDao.upsert(capture(states)) }
        assertThat(states.last { it.taskId == ID }.lastServerRevision).isEqualTo(5)
    }

    @Test
    fun uploadsAreCappedSoOneRunCostsTheSameNoMatterHowManyRowsArePending() = runTest {
        engine.runOnce()

        // 상한을 넘는 행은 다음 실행이 이어서 보낸다 — 어디까지 보냈는지를 따로 기억하지 않는다.
        coVerify(exactly = 1) { taskDao.getPendingSync(TaskSyncEngine.UPLOAD_LIMIT) }
        assertThat(TaskSyncEngine.UPLOAD_LIMIT).isEqualTo(100)
    }

    @Test
    fun createsGoOutBeforePatchesAndPatchesBeforeDeletes() = runTest {
        pendingForUpload(
            row(ID, updatedAt = NOW),
            row(SECOND, updatedAt = NOW),
            row(THIRD, updatedAt = NOW, deletedAt = NOW),
        )
        coEvery { syncStateDao.getAll() } returns listOf(state(SECOND, 1), state(THIRD, 1))
        coEvery { remote.createTask(any()) } returns TaskCreatedResponse(id = ID, revision = 1)
        coEvery { remote.patchTask(SECOND, 1, any()) } returns serverRow(SECOND, revision = 2)
        coEvery { remote.deleteTask(THIRD, 1) } returns TaskDeletedResponse(id = THIRD, revision = 2)

        engine.runOnce()

        // 서버가 자식의 parentId 로 최상위 행을 찾으므로 생성이 먼저다.
        coVerify(ordering = Ordering.ORDERED) {
            remote.createTask(any())
            remote.patchTask(SECOND, 1, any())
            remote.deleteTask(THIRD, 1)
        }
    }

    @Test
    fun anAuthenticationFailureStopsTheRunAndLeavesUnsentStateAlone() = runTest {
        pendingForUpload(row(ID, updatedAt = NOW), row(SECOND, updatedAt = NOW))
        coEvery { remote.createTask(any()) } throws httpError(401)

        val result = engine.runOnce()

        assertThat(result).isEqualTo(SyncRunResult.Unauthenticated)
        coVerify(exactly = 0) { syncStateDao.upsert(any()) }
    }

    @Test
    fun aRowTheServerAlreadyDeletedIsReflectedLocallyAndStopsComingBack() = runTest {
        pendingForUpload(row(ID, updatedAt = NOW))
        coEvery { syncStateDao.getAll() } returns listOf(state(ID, 1))
        coEvery { remote.patchTask(ID, 1, any()) } throws httpError(409, TASK_DELETED_BODY)
        coEvery { taskDao.getTaskIncludingDeleted(ID) } returns row(ID, updatedAt = NOW, deletedAt = NOW)

        engine.runOnce()

        coVerify(exactly = 1) { taskDao.softDeleteWithSubtasks(ID, any(), any()) }
        val states = mutableListOf<TaskSyncStateEntity>()
        coVerify { syncStateDao.upsert(capture(states)) }
        // 전송 완료로 표시하지 않으면 같은 행이 매 실행마다 같은 충돌로 되돌아온다.
        assertThat(states.last { it.taskId == ID }.syncedUpdatedAt).isEqualTo(NOW)
    }

    @Test
    fun aServerPlannedTimeIsStoredAsTheSameStringAndReleasesTheMarkByBatchRead() = runTest {
        serverHas(TaskIdDto(id = ID, revision = 3))
        coEvery { taskDao.getAllIds() } returns listOf(ID)
        coEvery { syncStateDao.getAll() } returns listOf(state(ID, revision = 2, synced = OLD))
        marked(ID)
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(
            serverRow(ID, revision = 3, plannedFor = "2026-09-22", plannedTime = "14:30"),
        )

        engine.runOnce()

        val written = slot<TaskEntity>()
        coVerify { taskDao.upsert(capture(written)) }
        assertThat(written.captured.plannedFor).isEqualTo("2026-09-22")
        assertThat(written.captured.plannedTime).isEqualTo("14:30")
        // 쓰기가 실패한 행의 표식이 먼저 풀려 사라지지 않게, 푸는 것은 쓴 뒤다.
        coVerify(ordering = Ordering.ORDERED) {
            taskDao.upsert(any())
            taskDao.releaseRefetchMark(ID, PlannedTimeRefetchRelease.BATCH_READ)
        }
    }

    @Test
    fun aWipedLocalCacheIsRestoredWithTheServersDateAndTime() = runTest {
        serverHas(TaskIdDto(id = ID, revision = 1))
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(
            serverRow(ID, plannedFor = "2026-09-22", plannedTime = "14:30"),
        )

        engine.runOnce()

        val written = slot<TaskEntity>()
        coVerify { taskDao.upsert(capture(written)) }
        assertThat(written.captured.plannedFor).isEqualTo("2026-09-22")
        assertThat(written.captured.plannedTime).isEqualTo("14:30")
    }

    @Test
    fun aMarkedRowWhoseRevisionMatchesTheServerIsStillBatchReadAndReleased() = runTest {
        serverHas(TaskIdDto(id = ID, revision = 3), TaskIdDto(id = SECOND, revision = 3))
        coEvery { taskDao.getAllIds() } returns listOf(ID, SECOND)
        coEvery { syncStateDao.getAll() } returns listOf(
            state(ID, revision = 3, synced = OLD),
            state(SECOND, revision = 3, synced = OLD),
        )
        marked(ID)
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(serverRow(ID, revision = 3, plannedTime = "14:30"))

        engine.runOnce()

        coVerify(exactly = 1) { remote.batchRead(listOf(ID)) }
        coVerify(exactly = 0) { remote.batchRead(match { SECOND in it }) }
        coVerify(exactly = 1) { taskDao.releaseRefetchMark(ID, PlannedTimeRefetchRelease.BATCH_READ) }
    }

    @Test
    fun aMarkedRowWithUnsentEditsIsNotOverwrittenByTheBatchRead() = runTest {
        serverHas(TaskIdDto(id = ID, revision = 2))
        coEvery { taskDao.getAllIds() } returns listOf(ID)
        coEvery { syncStateDao.getAll() } returns listOf(state(ID, revision = 2, synced = OLD))
        marked(ID)
        pendingForUpload(row(ID, updatedAt = NOW))
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(
            serverRow(ID, revision = 2, plannedFor = "2026-09-23", plannedTime = "14:30"),
        )
        coEvery { remote.patchTask(ID, 2, any()) } returns serverRow(ID, revision = 3, plannedTime = "14:30")

        engine.runOnce()

        // 기기의 날짜가 서버와 다를 수 있어 일괄 조회 값을 쓰지 않는다 — 시각은 PATCH 응답으로 받는다.
        coVerify(exactly = 1) { remote.batchRead(listOf(ID)) }
        coVerify(exactly = 0) { taskDao.upsert(any()) }
        coVerify(exactly = 0) { taskDao.releaseRefetchMark(any(), any()) }
    }

    @Test
    fun aMarkedRowsPatchBodyHasNoPlannedTimeKeyWhileAnUnmarkedRowSendsDateAndTime() = runTest {
        marked(ID)
        pendingForUpload(
            row(ID, updatedAt = NOW, plannedFor = "2026-09-22"),
            row(SECOND, updatedAt = NOW, plannedFor = "2026-09-22", plannedTime = "16:00"),
        )
        coEvery { syncStateDao.getAll() } returns listOf(state(ID, 1), state(SECOND, 1))
        coEvery { remote.patchTask(ID, 1, any()) } returns serverRow(ID, revision = 2)
        coEvery { remote.patchTask(SECOND, 1, any()) } returns serverRow(SECOND, revision = 2)

        engine.runOnce()

        val markedBody = slot<JsonObject>()
        val unmarkedBody = slot<JsonObject>()
        coVerify { remote.patchTask(ID, 1, capture(markedBody)) }
        coVerify { remote.patchTask(SECOND, 1, capture(unmarkedBody)) }
        assertThat(markedBody.captured.containsKey("plannedTime")).isFalse()
        assertThat(markedBody.captured.containsKey("plannedFor")).isTrue()
        assertThat(unmarkedBody.captured.containsKey("plannedFor")).isTrue()
        assertThat(unmarkedBody.captured["plannedTime"]).isEqualTo(JsonPrimitive("16:00"))
    }

    @Test
    fun aPatchResponseTimeIsAppliedOnlyForMarkedRowsAndKeepsTheSentStamp() = runTest {
        marked(ID)
        pendingForUpload(row(ID, updatedAt = NOW), row(SECOND, updatedAt = NOW))
        coEvery { syncStateDao.getAll() } returns listOf(state(ID, 1), state(SECOND, 1))
        coEvery { remote.patchTask(ID, 1, any()) } returns serverRow(ID, revision = 2, plannedTime = "14:30")
        coEvery { remote.patchTask(SECOND, 1, any()) } returns serverRow(SECOND, revision = 2, plannedTime = "16:00")

        engine.runOnce()

        coVerify(exactly = 1) { taskDao.applyPatchedPlannedTime(ID, "14:30") }
        coVerify(exactly = 0) { taskDao.applyPatchedPlannedTime(SECOND, any()) }
        coVerify(exactly = 0) { taskDao.releaseRefetchMark(any(), any()) }
        coVerify(exactly = 0) { taskDao.upsert(any()) }
        val states = mutableListOf<TaskSyncStateEntity>()
        coVerify { syncStateDao.upsert(capture(states)) }
        assertThat(states.last { it.taskId == ID }.syncedUpdatedAt).isEqualTo(NOW)
        coVerify(ordering = Ordering.ORDERED) {
            syncStateDao.upsert(match { it.taskId == ID })
            taskDao.applyPatchedPlannedTime(ID, "14:30")
        }
    }

    @Test
    fun aRevisionConflictKeepsTheMarkAndTheNextRunStillOmitsPlannedTime() = runTest {
        marked(ID)
        pendingForUpload(row(ID, updatedAt = NOW, plannedFor = "2026-09-22"))
        coEvery { syncStateDao.getAll() } returns listOf(state(ID, 1))
        coEvery { remote.patchTask(ID, 1, any()) } throws httpError(412)
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(serverRow(ID, revision = 9, plannedTime = "14:30"))

        engine.runOnce()

        coVerify(exactly = 0) { taskDao.releaseRefetchMark(any(), any()) }
        coVerify(exactly = 0) { taskDao.applyPatchedPlannedTime(any(), any()) }

        coEvery { syncStateDao.getAll() } returns listOf(state(ID, 9))
        coEvery { remote.patchTask(ID, 9, any()) } returns serverRow(ID, revision = 10, plannedTime = "14:30")
        engine.runOnce()

        val body = slot<JsonObject>()
        coVerify { remote.patchTask(ID, 9, capture(body)) }
        assertThat(body.captured.containsKey("plannedTime")).isFalse()
    }

    @Test
    fun aMarkedRowTheServerLacksIsCreatedWithTheDeviceValueAndReleasedByTheCreatedPath() = runTest {
        marked(ID)
        pendingForUpload(
            row(ID, updatedAt = NOW, plannedFor = "2026-09-22", plannedTime = "14:30"),
            row(SECOND, updatedAt = NOW),
        )
        coEvery { remote.createTask(any()) } returns TaskCreatedResponse(id = ID, revision = 1)

        engine.runOnce()

        val requests = mutableListOf<TaskUpsertRequest>()
        coVerify(exactly = 2) { remote.createTask(capture(requests)) }
        assertThat(requests.first { it.id == ID }.plannedTime).isEqualTo("14:30")
        coVerify(exactly = 1) { taskDao.releaseRefetchMark(ID, PlannedTimeRefetchRelease.CREATED) }
        coVerify(exactly = 0) { taskDao.releaseRefetchMark(SECOND, any()) }
        coVerify(ordering = Ordering.ORDERED) {
            syncStateDao.upsert(match { it.taskId == ID })
            taskDao.releaseRefetchMark(ID, PlannedTimeRefetchRelease.CREATED)
        }
    }

    @Test
    fun aMarkedRowTurnedIntoAPatchByAnAlreadyExistsConflictStillOmitsPlannedTime() = runTest {
        marked(ID)
        pendingForUpload(row(ID, updatedAt = NOW, plannedFor = "2026-09-22"))
        coEvery { remote.createTask(any()) } throws httpError(409, ALREADY_EXISTS_BODY)
        coEvery { remote.batchRead(listOf(ID)) } returns listOf(serverRow(ID, revision = 4))
        coEvery { remote.patchTask(ID, 4, any()) } returns serverRow(ID, revision = 5, plannedTime = "14:30")

        engine.runOnce()

        val body = slot<JsonObject>()
        coVerify { remote.patchTask(ID, 4, capture(body)) }
        assertThat(body.captured.containsKey("plannedTime")).isFalse()
        coVerify(exactly = 1) { taskDao.applyPatchedPlannedTime(ID, "14:30") }
        coVerify(exactly = 0) { taskDao.releaseRefetchMark(any(), any()) }
    }

    @Test
    fun aNotFoundOrRemotelyDeletedRowLeavesItsMark() = runTest {
        marked(ID, SECOND)
        pendingForUpload(row(ID, updatedAt = NOW), row(SECOND, updatedAt = NOW))
        coEvery { syncStateDao.getAll() } returns listOf(state(ID, 1), state(SECOND, 1))
        coEvery { remote.patchTask(ID, 1, any()) } throws httpError(404)
        coEvery { remote.patchTask(SECOND, 1, any()) } throws httpError(409, TASK_DELETED_BODY)
        coEvery { taskDao.getTaskIncludingDeleted(SECOND) } returns row(SECOND, updatedAt = NOW, deletedAt = NOW)

        engine.runOnce()

        coVerify(exactly = 1) { taskDao.softDeleteWithSubtasks(SECOND, any(), any()) }
        coVerify(exactly = 0) { taskDao.releaseRefetchMark(any(), any()) }
        coVerify(exactly = 0) { taskDao.applyPatchedPlannedTime(any(), any()) }
    }

    @Test
    fun marksAreReadAfterThePendingRowsSoARowReleasedInBetweenIsNotSentWithoutItsTime() = runTest {
        var marks = listOf(ID)
        coEvery { taskDao.refetchMarkIds() } coAnswers { marks }
        coEvery { taskDao.getPendingSync(TaskSyncEngine.UPLOAD_LIMIT) } coAnswers {
            // 미전송 행을 읽은 직후 사용자가 시각을 정해 표식이 풀린다.
            listOf(row(ID, updatedAt = NOW, plannedFor = "2026-09-22")).also { marks = emptyList() }
        }
        coEvery { syncStateDao.getAll() } returns listOf(state(ID, 1))
        coEvery { remote.patchTask(ID, 1, any()) } returns serverRow(ID, revision = 2)

        engine.runOnce()

        val body = slot<JsonObject>()
        coVerify { remote.patchTask(ID, 1, capture(body)) }
        assertThat(body.captured.containsKey("plannedTime")).isTrue()
        coVerify(exactly = 0) { taskDao.applyPatchedPlannedTime(any(), any()) }
        coVerify(ordering = Ordering.ORDERED) {
            taskDao.getPendingSync(TaskSyncEngine.UPLOAD_LIMIT)
            taskDao.refetchMarkIds()
        }
    }

    private fun marked(vararg ids: String) {
        coEvery { taskDao.refetchMarkIds() } returns ids.toList()
    }

    private fun serverHas(vararg items: TaskIdDto) {
        coEvery { remote.taskIds(null, any()) } returns TaskIdsResponse(items.toList(), null)
    }

    @Test
    fun aFocusSegmentWaitsUntilBothOfItsTasksAreOnTheServer() = runTest {
        coEvery { focusRecordDao.getPendingUpload(any()) } returns listOf(segment())
        coEvery { syncStateDao.get(ID) } returns state(ID, revision = null)

        engine.runOnce()

        // 보내 봐야 결과가 같고 왕복만 는다 — 실패를 흐름 제어로 쓰지 않는다.
        coVerify(exactly = 0) { remote.uploadFocusRecord(any()) }
        coVerify(exactly = 0) { focusUploadStateDao.upsert(any()) }
    }

    @Test
    fun aFocusSegmentGoesUpOnceItsTasksAreOnTheServerAndIsThenMarkedUploaded() = runTest {
        coEvery { focusRecordDao.getPendingUpload(any()) } returns listOf(segment())
        coEvery { syncStateDao.get(ID) } returns state(ID, revision = 3)

        engine.runOnce()

        coVerify(exactly = 1) { remote.uploadFocusRecord(any()) }
        val marks = mutableListOf<FocusRecordUploadStateEntity>()
        coVerify { focusUploadStateDao.upsert(capture(marks)) }
        assertThat(marks.single().recordId).isEqualTo(SEGMENT)
        // 누적은 구간을 저장할 때 이미 한 번 더했다.
        coVerify(exactly = 0) { taskDao.addFocusedSeconds(any(), any(), any()) }
    }

    @Test
    fun aSegmentRejectedForDifferentContentIsHeldInsteadOfGettingANewId() = runTest {
        coEvery { focusRecordDao.getPendingUpload(any()) } returns listOf(segment())
        coEvery { syncStateDao.get(ID) } returns state(ID, revision = 3)
        coEvery { remote.uploadFocusRecord(any()) } throws httpError(409, RECORD_CONFLICT_BODY)

        val result = engine.runOnce()

        // 우회하면 같은 집중 시간이 서버에 두 번 쌓인다.
        coVerify(exactly = 0) { focusUploadStateDao.upsert(any()) }
        assertThat((result as SyncRunResult.Completed).held).isEqualTo(1)
    }

    private fun segment() = FocusRecordEntity(
        id = SEGMENT,
        taskId = ID,
        rootTaskId = ID,
        startedAt = OLD,
        endedAt = NOW,
        seconds = 540,
        mode = "stopwatch",
        sessionId = "7e23f208-8dd1-4a4e-b7f5-464efcb4e782",
        createdAt = NOW,
    )

    private fun pendingForUpload(vararg rows: TaskEntity) {
        coEvery { taskDao.getPendingSync(TaskSyncEngine.UPLOAD_LIMIT) } returns rows.toList()
        coEvery { taskDao.getPendingSync(TaskSyncEngine.NO_LIMIT) } returns rows.toList()
    }

    private fun row(
        id: String,
        updatedAt: String = OLD,
        deletedAt: String? = null,
        focusedSeconds: Int = 0,
        parentId: String? = null,
        plannedFor: String? = null,
        plannedTime: String? = null,
    ) = TaskEntity(
        id = id,
        title = "할 일",
        plannedFor = plannedFor,
        plannedTime = plannedTime,
        parentId = parentId,
        sortOrder = 1024,
        createdAt = OLD,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        focusedSeconds = focusedSeconds,
    )

    private fun serverRow(
        id: String,
        title: String = "할 일",
        parentId: String? = null,
        focusedSeconds: Long = 0,
        revision: Long = 1,
        plannedFor: String? = null,
        plannedTime: String? = null,
    ) = TaskDto(
        id = id,
        title = title,
        plannedFor = plannedFor,
        plannedTime = plannedTime,
        status = "active",
        parentId = parentId,
        sortOrder = 1024,
        createdAt = OLD,
        updatedAt = OLD,
        focusedSeconds = focusedSeconds,
        measurementStatus = MeasurementStatus.OBSERVABLE,
        revision = revision,
    )

    private fun state(id: String, revision: Long?, synced: String? = null) = TaskSyncStateEntity(
        taskId = id,
        measurementStatus = MeasurementStatus.OBSERVABLE,
        lastServerRevision = revision,
        syncedUpdatedAt = synced,
    )

    private fun httpError(code: Int, body: String? = null) = HttpResponseException(
        status = HttpResponseStatus.create(code),
        rawCode = code,
        errorRequestUrl = "https://api.example.test/api/v1/tasks",
        msg = "failed",
        cause = body?.let(::Throwable),
    )

    private companion object {
        const val ID = "f1506d62-f730-4c5c-8c11-e12ce895e471"
        const val SECOND = "69c8d6d0-0e68-45fa-80fb-523748ef1b26"
        const val THIRD = "34d73cfb-c6f6-4c91-a8d5-7f5424e7fd4d"
        const val CHILD = "8a1b0f2c-1111-4c4c-9999-aaaaaaaaaaaa"
        const val OLD = "2026-09-22T01:00:00.000Z"
        const val NOW = "2026-09-22T02:00:00.000Z"
        const val ALREADY_EXISTS_BODY = "{\"code\":\"TASK_ALREADY_EXISTS\"}"
        const val TASK_DELETED_BODY = "{\"code\":\"TASK_DELETED\"}"
        const val RECORD_CONFLICT_BODY = "{\"code\":\"RECORD_CONTENT_CONFLICT\"}"
        const val SEGMENT = "34d73cfb-c6f6-4c91-a8d5-7f5424e7fd4d"
    }
}
