package com.untangle.feature.todo.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.toPlannedTimeKey
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.retryOnError
import com.untangle.feature.todo.data.local.TodoPreferencesDataSource
import com.untangle.feature.todo.data.mapper.toCode
import com.untangle.feature.todo.data.mapper.toDomain
import com.untangle.feature.todo.data.mapper.toInstantOrNull
import com.untangle.feature.todo.data.mapper.toSubtask
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject

/** `tasks.importance` 컬럼의 LOW wire 코드 — 신규 행은 항상 이 값으로 고정 insert된다. */
private const val IMPORTANCE_LOW = 3

internal class TodoRepositoryImpl internal constructor(
    private val dao: TaskDao,
    private val transactionRunner: TransactionRunner,
    private val preferences: TodoPreferencesDataSource,
    private val crashReporter: CrashReporter,
    private val clock: Clock,
) : TodoRepository {

    /** Hilt는 기본값 파라미터를 채우지 못한다 — 주입 진입점은 시계 없는 이 생성자다. */
    @Inject
    constructor(
        dao: TaskDao,
        transactionRunner: TransactionRunner,
        preferences: TodoPreferencesDataSource,
        crashReporter: CrashReporter,
    ) : this(dao, transactionRunner, preferences, crashReporter, Clock.systemDefaultZone())

    override fun observeInboxTasks(doneSince: LocalDate): Flow<List<Todo>> =
        dao.observeInbox(doneSince.atStartOfDay(clock.zone).toInstant().toUtcIsoMillis())
            .retryOnError(crashReporter::recordException)
            .map { rows ->
                val (parents, children) = rows.partition { it.parentId == null }
                val byParent = children.groupBy(TaskEntity::parentId)
                parents.map { parent ->
                    parent.toDomain().copy(subtasks = byParent[parent.id].orEmpty().map(TaskEntity::toSubtask))
                }
            }
            // 수집자가 viewModelScope라 그대로 두면 행 수에 비례하는 가공이 메인 스레드에서 돈다.
            .flowOn(Dispatchers.Default)

    override suspend fun add(
        title: String,
        estimatedMinutes: Int?,
        parentId: String?,
        memo: String?,
    ): String {
        val id = UUID.randomUUID().toString()
        val now = utcNowIsoMillis()
        dao.upsert(
            TaskEntity(
                id = id,
                title = title,
                memo = memo,
                importance = IMPORTANCE_LOW,
                estimatedMinutes = estimatedMinutes,
                status = TaskStatus.ACTIVE.toCode(),
                parentId = parentId,
                // 부모가 서버에 없는데 자식만 올라가면 동기화가 실패한다 — 샘플 아래 행은 부모를 따른다.
                isSample = parentId?.let { dao.getTask(it)?.isSample } ?: false,
                // TODO(#532): 하위 할 일의 날짜 규칙이 정해지면 바꾼다. 지금은 논리적 오늘이다.
                plannedFor = if (parentId == null) null else logicalTodayKey(),
                // UUID PK엔 삽입 순서가 없어 sort_order가 대신한다 — insert 전에 형제 gap 슬롯을 선점.
                sortOrder = dao.nextSortOrder(parentId),
                createdAt = now,
                updatedAt = now,
            ),
        )
        return id
    }

    override suspend fun updateDetails(
        id: String,
        title: String,
        memo: String?,
        estimatedMinutes: Int?,
    ) {
        val now = utcNowIsoMillis()
        dao.updateDetails(
            id = id,
            title = title,
            memo = memo,
            estimatedMinutes = estimatedMinutes,
            editedAt = now,
            updatedAt = now,
        )
    }

    override suspend fun updateTitle(id: String, title: String) {
        val now = utcNowIsoMillis()
        dao.updateTitle(id = id, title = title, editedAt = now, updatedAt = now)
    }

    override suspend fun setSchedules(
        day: LocalDate?,
        startTime: LocalTime?,
        remindAts: Map<String, Instant?>,
    ): Set<String> {
        val now = utcNowIsoMillis()
        return transactionRunner.run {
            val nowInstant = clock.instant()
            val dayKey = day?.toString()
            val startKey = startTime?.toPlannedTimeKey()
            remindAts.mapNotNullTo(mutableSetOf()) { (id, remindAt) ->
                // 저장된 값과 같으면 손대지 않은 알림이다 — 지난 시각이어도 거절하지 않는다.
                // Instant로 비교한다 — 채팅 적용이 쓴 remind_at은 밀리초 표기로 정규화돼 있지 않을 수 있다.
                val isRejected = remindAt != null && remindAt.isBefore(nowInstant) &&
                    remindAt != dao.getTask(id)?.remindAt.toInstantOrNull()
                dao.setPlannedDateTime(id, dayKey, startKey, now)
                dao.setRemindAt(id, remindAt?.toUtcIsoMillis().takeUnless { isRejected }, now)
                id.takeIf { isRejected }
            }
        }
    }

    override suspend fun setStatus(id: String, status: TaskStatus): Boolean {
        val now = utcNowIsoMillis()
        // 상태 전이는 콘텐츠 편집이 아니다 — updated_at만 갱신(edited_at 불변).
        dao.setStatus(
            id = id,
            status = status.toCode(),
            completedAt = if (status == TaskStatus.DONE) now else null,
            updatedAt = now,
        )
        if (status != TaskStatus.DONE) return false
        // 마지막 하위를 끝내면 부모도 같은 스탬프로 done 이다. 부모 행이면 대상이 없어 0 이다.
        return dao.completeParentIfSubtasksDone(subtaskId = id, completedAt = now, updatedAt = now) > 0
    }

    override suspend fun delete(id: String): String {
        val now = utcNowIsoMillis()
        dao.softDeleteWithSubtasks(id, deletedAt = now, updatedAt = now)
        return now
    }

    override suspend fun deleteAll(ids: List<String>): String {
        val now = utcNowIsoMillis()
        transactionRunner.run { ids.forEach { dao.softDeleteWithSubtasks(it, deletedAt = now, updatedAt = now) } }
        return now
    }

    override suspend fun restoreAll(ids: List<String>, deletedAt: String) {
        val now = utcNowIsoMillis()
        transactionRunner.run { ids.forEach { dao.restoreSoftDeleted(it, deletedAt = deletedAt, updatedAt = now) } }
    }

    override suspend fun reorder(ids: List<String>) = dao.reorder(ids, updatedAt = utcNowIsoMillis())

    override fun observeDoneHidden(): Flow<Boolean> = preferences.doneHidden

    override suspend fun setDoneHidden(hidden: Boolean) = preferences.setDoneHidden(hidden)

    override suspend fun isReviewPrompted(): Boolean = preferences.reviewPrompted.first()

    override suspend fun markReviewPrompted() = preferences.setReviewPrompted()

    override suspend fun countCompletedDays(): Int =
        dao.getCompletedAtStamps().mapNotNullTo(mutableSetOf()) { stamp ->
            runCatching { logicalToday(Clock.fixed(Instant.parse(stamp), clock.zone)) }.getOrNull()
        }.size
}
