package com.untangle.sync.data

import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.FocusRecordUploadStateDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.dao.TaskSyncStateDao
import com.untangle.core.database.model.MeasurementStatus
import com.untangle.core.database.model.FocusRecordUploadStateEntity
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.model.TaskSyncStateEntity
import com.untangle.sync.data.remote.SyncFailure
import com.untangle.sync.data.remote.datasource.TaskSyncRemoteDataSource
import com.untangle.sync.data.remote.dto.TaskDto
import com.untangle.sync.data.remote.dto.TaskIdDto
import com.untangle.sync.data.remote.dto.toEntityOrNull
import com.untangle.sync.data.remote.dto.toPatchRequest
import com.untangle.sync.data.remote.dto.toUpsertRequest
import com.untangle.sync.data.remote.dto.toUploadRequest
import com.untangle.sync.data.remote.toSyncFailure
import kotlinx.serialization.json.Json
import javax.inject.Inject

internal sealed interface SyncRunResult {
    /** [held] = 이번 실행에서 보류한 행. 충돌이 풀리면 다음 실행이 같은 값을 다시 보낸다. */
    data class Completed(val applied: Int, val sent: Int, val held: Int) : SyncRunResult

    /** 토큰 갱신까지 실패했다. 미전송 상태는 그대로 두고 실행만 멈춘다. */
    data object Unauthenticated : SyncRunResult

    /** 내려받기 단계가 전송 실패로 끝났다. 무엇이 낡았는지 모르는 채 올려보내지 않는다. */
    data object Unreachable : SyncRunResult
}

/**
 * 한 번의 실행이 도는 순서를 **이 클래스 하나가** 소유한다 — 조각이 갈리면 무엇이 먼저 나가는지를
 * 한자리에서 읽을 수 없다. 언제 이 실행이 시작되는지는 이 클래스가 모른다.
 */
internal class TaskSyncEngine @Inject constructor(
    private val taskDao: TaskDao,
    private val syncStateDao: TaskSyncStateDao,
    private val focusRecordDao: FocusRecordDao,
    private val focusUploadStateDao: FocusRecordUploadStateDao,
    private val remote: TaskSyncRemoteDataSource,
    private val json: Json,
    private val transactionRunner: TransactionRunner,
    private val tokenManager: TokenManager,
) {

    suspend fun runOnce(): SyncRunResult {
        val serverIds = try {
            pageServerIds()
        } catch (t: Throwable) {
            return when (t.toSyncFailure(json)) {
                SyncFailure.Unauthorized -> SyncRunResult.Unauthenticated
                else -> SyncRunResult.Unreachable
            }
        }

        val applied = try {
            applyServerRows(serverIds)
        } catch (e: SessionEndedException) {
            return SyncRunResult.Unauthenticated
        } catch (t: Throwable) {
            return when (t.toSyncFailure(json)) {
                SyncFailure.Unauthorized -> SyncRunResult.Unauthenticated
                else -> SyncRunResult.Unreachable
            }
        }

        return when (val outcome = upload(refreshTombstones = true)) {
            is Upload.Aborted -> SyncRunResult.Unauthenticated
            is Upload.Done -> {
                // 구간은 그것이 가리키는 두 할 일이 서버에 올라간 뒤에 올린다 — 계약이 정한 순서다.
                val records = uploadFocusRecords()
                SyncRunResult.Completed(
                    applied = applied,
                    sent = outcome.sent + records.sent,
                    held = outcome.held + records.held,
                )
            }
        }
    }

    /**
     * 올려보내기만 하는 실행. ID 대조·tombstone 재조회·구간 업로드를 건너뛰고, 직전 묶음이 하나라도 보냈고
     * 미전송이 남았으면 다음 묶음으로 간다 — 전부 보류된 묶음을 되풀이하면 끝나지 않는다.
     */
    suspend fun runUploadOnly(): SyncRunResult {
        var sent = 0
        var held = 0
        do {
            val outcome = upload(refreshTombstones = false)
            if (outcome !is Upload.Done) return SyncRunResult.Unauthenticated
            sent += outcome.sent
            held += outcome.held
        } while (outcome.sent > 0 && taskDao.getPendingSync(1).isNotEmpty())
        return SyncRunResult.Completed(applied = 0, sent = sent, held = held)
    }

    // ---------- 내려받기 ----------

    /**
     * `nextCursor` 가 빌 때까지 이어서 조회한다. 첫 페이지만 보고 끝내면 그 뒤의 행이 영영
     * 내려오지 않는다.
     *
     * [MAX_ID_PAGES] 는 이 루프의 종료 조건을 서버 응답 하나에만 맡기지 않기 위한 것이다 — 같은
     * 커서를 되풀이해 주는 서버를 만나면 뮤텍스를 쥔 채 영원히 돈다.
     */
    private suspend fun pageServerIds(): List<TaskIdDto> {
        val all = mutableListOf<TaskIdDto>()
        var cursor: String? = null
        var pages = 0
        do {
            val page = remote.taskIds(cursor)
            all += page.items.orEmpty()
            cursor = page.nextCursor
            pages++
        } while (cursor != null && pages < MAX_ID_PAGES)
        return all
    }

    private suspend fun applyServerRows(serverIds: List<TaskIdDto>): Int {
        val localIds = taskDao.getAllIds().toMutableSet()
        val states = syncStateDao.getAll().associateBy { it.taskId }

        // 기기에 없는 id 와 저장한 revision 이 서버와 다른 id. 캐시가 비어 있으면 전부가 대상이
        // 되고 그것이 곧 복구 경로다 — 복구를 위한 별도 분기를 두지 않는다.
        val serverRevisions = serverIds.mapNotNull { dto -> dto.id?.let { it to dto.revision } }.toMap()
        val stale = serverRevisions.keys.filter { id ->
            id !in localIds || states[id]?.lastServerRevision != serverRevisions[id]
        }
        if (stale.isEmpty()) return 0

        val pendingIds = taskDao.getPendingSync(NO_LIMIT).mapTo(mutableSetOf()) { it.id }
        val rows = stale.chunked(TaskSyncRemoteDataSource.BATCH_READ_LIMIT)
            .flatMap { remote.batchRead(it) }

        // 부모가 기기에도 응답에도 없으면 같은 API 로 한 번 더 조회한다 — `tasks.parent_id` 에
        // 자기 참조 외래 키가 걸려 있어 부모 없이 자식을 저장하면 실패한다.
        val fetchedIds = rows.mapNotNullTo(mutableSetOf()) { it.id }
        val missingParents = rows.mapNotNull { it.parentId }
            .filter { it !in fetchedIds && it !in localIds }
            .distinct()
        val parents = if (missingParents.isEmpty()) {
            emptyList()
        } else {
            missingParents.chunked(TaskSyncRemoteDataSource.BATCH_READ_LIMIT)
                .flatMap { remote.batchRead(it) }
        }

        var applied = 0
        // 커밋마다 `tasks`를 관찰하는 화면이 목록을 다시 읽고 다시 그리므로, 행마다가 아니라 묶음마다 커밋한다.
        for (chunk in (parents + rows).sortedBy { it.parentId != null }.chunked(APPLY_CHUNK)) {
            // 인증 상태 확인과 쓰기가 한 트랜잭션이라 세션 폐기의 `tasks` 삭제와 끼어들지 않는다 — 따로 돌면
            // 확인을 통과한 뒤 끝난 삭제 위에 이전 계정의 행을 다시 쓴다.
            applied += transactionRunner.run {
                if (tokenManager.authState.value != AuthState.Authenticated) return@run null
                chunk.count { applyRow(it, localIds, pendingIds, states) }
            } ?: throw SessionEndedException()
        }
        return applied
    }

    /** 호출자가 연 트랜잭션 안에서만 부른다. */
    private suspend fun applyRow(
        dto: TaskDto,
        localIds: MutableSet<String>,
        pendingIds: Set<String>,
        states: Map<String, TaskSyncStateEntity>,
    ): Boolean {
        val id = dto.id ?: return false
        // 미전송 행에는 서버 값을 쓰지 않는다 — 아직 올리지 못한 기기 변경이 조용히 사라진다.
        if (id in pendingIds) return false
        val parentId = dto.parentId
        if (parentId != null && parentId !in localIds) return false

        val entity = dto.toEntityOrNull(taskDao.getTaskIncludingDeleted(id)) ?: return false
        taskDao.upsert(entity)
        syncStateDao.upsert(
            TaskSyncStateEntity(
                taskId = id,
                // 계측 집단은 상태 행을 처음 만들 때 한 번 정하고 그 뒤에 바꾸지 않는다.
                measurementStatus = states[id]?.measurementStatus
                    ?: dto.measurementStatus
                    ?: MeasurementStatus.INSUFFICIENT_DATA,
                lastServerRevision = dto.revision,
                syncedUpdatedAt = entity.updatedAt,
            ),
        )
        localIds += id
        return true
    }

    // ---------- 올려보내기 ----------

    private sealed interface Upload {
        data class Done(val sent: Int, val held: Int) : Upload
        data object Aborted : Upload
    }

    private suspend fun upload(refreshTombstones: Boolean): Upload {
        val pending = taskDao.getPendingSync(UPLOAD_LIMIT)
        if (pending.isEmpty()) return Upload.Done(sent = 0, held = 0)
        val states = syncStateDao.getAll().associateBy { it.taskId }

        val creates = mutableListOf<TaskEntity>()
        val patches = mutableListOf<TaskEntity>()
        val deletes = mutableListOf<TaskEntity>()
        for (row in pending) {
            when {
                // 서버에 없는 행은 생성이다. 지워졌는데 서버에 없으면 삭제 표식을 실어 보낸다
                // — 최초 이관에서 계약이 허용하는 형태다.
                states[row.id]?.lastServerRevision == null -> creates += row
                row.deletedAt != null -> deletes += row
                else -> patches += row
            }
        }

        var sent = 0
        var held = 0
        var deletedAnyParent = false

        for (row in creates) {
            when (sendRow { create(row, states) }) {
                Disposition.Sent -> sent++
                Disposition.Held -> held++
                Disposition.Abort -> return Upload.Aborted
            }
        }
        for (row in patches) {
            when (sendRow { patch(row, states) }) {
                Disposition.Sent -> sent++
                Disposition.Held -> held++
                Disposition.Abort -> return Upload.Aborted
            }
        }
        for (row in deletes) {
            when (sendRow { delete(row, states) }) {
                Disposition.Sent -> {
                    sent++
                    if (row.parentId == null) deletedAnyParent = true
                }
                Disposition.Held -> held++
                Disposition.Abort -> return Upload.Aborted
            }
        }

        // 서버가 자식까지 지웠고 그 최종 revision 은 ID 대조로만 알 수 있다.
        if (deletedAnyParent && refreshTombstones) runCatching { refreshRemoteTombstones() }

        return Upload.Done(sent, held)
    }

    private enum class Disposition { Sent, Held, Abort }

    // ---------- 집중 구간 ----------

    /**
     * 대상은 확인 표식이 없는 구간뿐이다. 구간 `id` 로만 중복을 가르며 타이머의 `session_id` 는
     * 쓰지 않는다 — 한 번의 타이머 실행이 여러 구간을 만든다.
     *
     * 올리기 전에 `task_id` 와 `root_task_id` 가 서버에 있는지 확인한다. 이 시점은 할 일 전송이
     * 이미 끝난 뒤라, 서버에 없는 할 일은 이번 실행에서 못 올린 할 일이다. 보내 봐야 결과가 같고
     * 왕복만 는다.
     */
    private suspend fun uploadFocusRecords(): Upload.Done {
        val pending = focusRecordDao.getPendingUpload(UPLOAD_LIMIT)
        if (pending.isEmpty()) return Upload.Done(sent = 0, held = 0)

        var sent = 0
        var held = 0
        for (record in pending) {
            val onServer = syncStateDao.get(record.taskId)?.lastServerRevision != null &&
                syncStateDao.get(record.rootTaskId)?.lastServerRevision != null
            if (!onServer) {
                held++
                continue
            }
            try {
                remote.uploadFocusRecord(record.toUploadRequest())
                // 누적은 구간을 저장할 때 이미 한 번 더했다 — 여기서 다시 더하지 않는다.
                focusUploadStateDao.upsert(
                    FocusRecordUploadStateEntity(recordId = record.id, uploadedAt = utcNowIsoMillis()),
                )
                sent++
            } catch (t: Throwable) {
                // 같은 id 에 다른 내용이면 보류한다. 새 id 를 발급해 우회하면 같은 집중 시간이
                // 서버에 두 번 쌓인다.
                if (t.toSyncFailure(json) == SyncFailure.Unauthorized) return Upload.Done(sent, held)
                held++
            }
        }
        return Upload.Done(sent, held)
    }

    /**
     * 한 행의 실패는 그 행에서 끝난다 — 실행 전체를 멈추는 것은 인증 실패뿐이다. 실패 번역은
     * [toSyncFailure] 한 지점이 하고 여기서는 그 결과에 따른 처리만 고른다.
     *
     * 회수 경로(412 · 404 · 서버가 이미 지운 행)는 [Disposition.Sent]가 아니다 — 기기 값이
     * 서버에 닿지 않은 채 다음 실행으로 넘어가므로 보낸 것으로 세면 보류가 보이지 않는다.
     */
    private suspend fun sendRow(block: suspend () -> Disposition): Disposition = try {
        block()
    } catch (t: Throwable) {
        if (t.toSyncFailure(json) == SyncFailure.Unauthorized) Disposition.Abort else Disposition.Held
    }

    private suspend fun create(row: TaskEntity, states: Map<String, TaskSyncStateEntity>): Disposition {
        val status = states[row.id]?.measurementStatus ?: MeasurementStatus.OBSERVABLE
        return try {
            val created = remote.createTask(row.toUpsertRequest(status))
            markSynced(row, created.revision, status)
            Disposition.Sent
        } catch (t: Throwable) {
            when (t.toSyncFailure(json)) {
                // 새 UUID 로 다시 만들지 않는다 — 같은 데이터가 두 행이 된다.
                SyncFailure.AlreadyExists -> adoptServerRevisionThenPatch(row, status)
                SyncFailure.RemotelyDeleted -> {
                    reflectRemoteDeletion(row, status)
                    Disposition.Held
                }
                else -> throw t
            }
        }
    }

    private suspend fun patch(row: TaskEntity, states: Map<String, TaskSyncStateEntity>): Disposition {
        val state = states[row.id]
        val status = state?.measurementStatus ?: MeasurementStatus.INSUFFICIENT_DATA
        val revision = state?.lastServerRevision ?: return Disposition.Held
        return try {
            val updated = remote.patchTask(row.id, revision, row.toPatchRequest())
            markSynced(row, updated.revision, status)
            Disposition.Sent
        } catch (t: Throwable) {
            when (t.toSyncFailure(json)) {
                // 기기 값을 그대로 두고 revision 만 갱신한다 — 다음 실행에서 같은 값이 새 revision
                // 으로 나가 서버를 덮는다. 지어낸 revision 으로 강제 재전송하지 않는다.
                SyncFailure.RevisionConflict -> {
                    refreshRevisionOnly(row.id, status)
                    Disposition.Held
                }
                // 로컬을 지우지 않고 서버 미저장으로 되돌린다 — 다음 실행이 생성 경로로 보낸다.
                SyncFailure.NotFound -> {
                    markUnsaved(row.id, status)
                    Disposition.Held
                }
                SyncFailure.RemotelyDeleted -> {
                    reflectRemoteDeletion(row, status)
                    Disposition.Held
                }
                else -> throw t
            }
        }
    }

    private suspend fun delete(row: TaskEntity, states: Map<String, TaskSyncStateEntity>): Disposition {
        val state = states[row.id]
        val status = state?.measurementStatus ?: MeasurementStatus.INSUFFICIENT_DATA
        val revision = state?.lastServerRevision ?: return Disposition.Held
        return try {
            val deleted = remote.deleteTask(row.id, revision)
            markSynced(row, deleted.revision, status)
            Disposition.Sent
        } catch (t: Throwable) {
            when (t.toSyncFailure(json)) {
                // 서버도 우리도 지워진 상태다. 같은 데이터를 다시 올리지 않는다.
                SyncFailure.RemotelyDeleted -> {
                    reflectRemoteDeletion(row, status)
                    Disposition.Held
                }
                SyncFailure.RevisionConflict -> {
                    refreshRevisionOnly(row.id, status)
                    Disposition.Held
                }
                else -> throw t
            }
        }
    }

    // ---------- 상태 쓰기 ----------

    /** 서버가 받아들인 행에만, **그때 보낸** `updated_at` 그대로 쓴다. */
    private suspend fun markSynced(row: TaskEntity, revision: Long?, status: String) {
        syncStateDao.upsert(
            TaskSyncStateEntity(
                taskId = row.id,
                measurementStatus = status,
                lastServerRevision = revision ?: syncStateDao.get(row.id)?.lastServerRevision,
                syncedUpdatedAt = row.updatedAt,
            ),
        )
    }

    private suspend fun refreshRevisionOnly(taskId: String, status: String) {
        val current = remote.batchRead(listOf(taskId)).firstOrNull { it.id == taskId } ?: return
        val state = syncStateDao.get(taskId)
        syncStateDao.upsert(
            TaskSyncStateEntity(
                taskId = taskId,
                measurementStatus = state?.measurementStatus ?: status,
                lastServerRevision = current.revision,
                // 기기 값을 덮지 않으므로 전송 스탬프도 옮기지 않는다 — 그 행은 미전송으로 남는다.
                syncedUpdatedAt = state?.syncedUpdatedAt,
            ),
        )
    }

    private suspend fun adoptServerRevisionThenPatch(row: TaskEntity, status: String): Disposition {
        val current = remote.batchRead(listOf(row.id)).firstOrNull { it.id == row.id }
            ?: return Disposition.Held
        val revision = current.revision ?: return Disposition.Held
        val updated = remote.patchTask(row.id, revision, row.toPatchRequest())
        markSynced(row, updated.revision, status)
        return Disposition.Sent
    }

    private suspend fun markUnsaved(taskId: String, status: String) {
        val state = syncStateDao.get(taskId)
        syncStateDao.upsert(
            TaskSyncStateEntity(
                taskId = taskId,
                measurementStatus = state?.measurementStatus ?: status,
                lastServerRevision = null,
                syncedUpdatedAt = null,
            ),
        )
    }

    /**
     * 서버가 이미 지운 행. 기기에도 반영하고 **전송 완료로 표시**한다 — 표시하지 않으면 같은 행이
     * 매 실행마다 같은 충돌로 되돌아온다.
     */
    private suspend fun reflectRemoteDeletion(row: TaskEntity, status: String) {
        if (row.deletedAt == null) {
            val now = utcNowIsoMillis()
            taskDao.softDeleteWithSubtasks(row.id, deletedAt = now, updatedAt = now)
        }
        val fresh = taskDao.getTaskIncludingDeleted(row.id) ?: return
        val state = syncStateDao.get(row.id)
        syncStateDao.upsert(
            TaskSyncStateEntity(
                taskId = row.id,
                measurementStatus = state?.measurementStatus ?: status,
                lastServerRevision = state?.lastServerRevision,
                syncedUpdatedAt = fresh.updatedAt,
            ),
        )
    }

    /**
     * 부모 삭제가 성공한 실행에서만 돈다. 서버에서 지워졌고 기기에서도 지워진 행의 revision 을
     * 받아 적어, 자식들이 보낼 것이 없는 상태로 미전송에서 빠지게 한다.
     */
    private suspend fun refreshRemoteTombstones() {
        val states = syncStateDao.getAll().associateBy { it.taskId }
        for (item in pageServerIds()) {
            val id = item.id ?: continue
            if (item.deletedAt == null) continue
            val local = taskDao.getTaskIncludingDeleted(id) ?: continue
            if (local.deletedAt == null) continue
            val state = states[id] ?: continue
            if (state.lastServerRevision == item.revision && state.syncedUpdatedAt == local.updatedAt) continue
            syncStateDao.upsert(
                state.copy(lastServerRevision = item.revision, syncedUpdatedAt = local.updatedAt),
            )
        }
    }

    internal companion object {
        /** 한 실행이 올려보내는 행의 상한. 한 실행의 비용을 행 수와 무관하게 일정하게 만든다. */
        const val UPLOAD_LIMIT = 100

        /** SQLite 의 `LIMIT` 의미 — 음수면 상한이 없다. */
        const val NO_LIMIT = -1

        /** 한 트랜잭션에 쓰는 서버 행 수. 크면 한 행의 쓰기 실패가 되돌리는 범위와 쓰기 잠금 시간이 함께 는다. */
        const val APPLY_CHUNK = TaskSyncRemoteDataSource.BATCH_READ_LIMIT

        private const val MAX_ID_PAGES = 200
    }
}

private class SessionEndedException : Exception()
