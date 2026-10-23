package com.untangle.feature.plan.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.atWallClock
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.toPlannedTimeKey
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.retryOnError
import com.untangle.feature.plan.data.local.PlanPreferencesDataSource
import com.untangle.feature.plan.data.mapper.toInstantOrNull
import com.untangle.feature.plan.data.mapper.toLocalTimeOrNull
import com.untangle.feature.plan.data.mapper.toPlanTaskDetail
import com.untangle.feature.plan.data.mapper.toPlanTasks
import com.untangle.feature.plan.domain.model.AddedPlanTask
import com.untangle.feature.plan.domain.model.DroppedAtWrite
import com.untangle.feature.plan.domain.model.EstimatedMinutesWrite
import com.untangle.feature.plan.domain.model.PlanDeletion
import com.untangle.feature.plan.domain.model.PlanListSection
import com.untangle.feature.plan.domain.model.PlacedPlanTask
import com.untangle.feature.plan.domain.model.PlanScheduleChange
import com.untangle.feature.plan.domain.model.PlanTask
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import com.untangle.feature.plan.domain.model.PlanTaskSchedule
import com.untangle.feature.plan.domain.model.PlanViewMode
import com.untangle.feature.plan.domain.model.ReminderMove
import com.untangle.feature.plan.domain.repository.PlanRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.inject.Inject

private const val STATUS_ACTIVE = "active"
private const val STATUS_DONE = "done"
/** `feature:todo`가 새 할 일에 주는 값과 같다(`tasks.importance` LOW). */
private const val IMPORTANCE_LOW = 3

internal class PlanRepositoryImpl internal constructor(
    private val taskDao: TaskDao,
    private val transactionRunner: TransactionRunner,
    private val preferences: PlanPreferencesDataSource,
    private val crashReporter: CrashReporter,
    private val clock: Clock,
) : PlanRepository {

    @Inject
    constructor(
        taskDao: TaskDao,
        transactionRunner: TransactionRunner,
        preferences: PlanPreferencesDataSource,
        crashReporter: CrashReporter,
    ) : this(taskDao, transactionRunner, preferences, crashReporter, Clock.systemDefaultZone())

    override fun today(): LocalDate = logicalToday(clock)

    override fun observeDay(day: LocalDate): Flow<List<PlanTask>> =
        taskDao.observePlanDay(day.toString())
            .retryOnError(crashReporter::recordException)
            .map { it.toPlanTasks() }

    override fun observeDaysWithTasks(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>> =
        taskDao.observeDaysWithParents(from.toString(), to.toString())
            .retryOnError(crashReporter::recordException)
            .map { days ->
                days.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()
            }

    override suspend fun setDone(taskId: String, plannedFor: LocalDate, isDone: Boolean): Boolean {
        val now = nowStamp()
        return taskDao.transitionStatusOfPlannedParent(
            id = taskId,
            day = plannedFor.toString(),
            from = if (isDone) STATUS_ACTIVE else STATUS_DONE,
            to = if (isDone) STATUS_DONE else STATUS_ACTIVE,
            completedAt = if (isDone) now else null,
            updatedAt = now,
        ) != null
    }

    override suspend fun addTask(
        title: String,
        memo: String?,
        day: LocalDate?,
        startTime: LocalTime?,
        estimatedMinutes: Int?,
        remindAt: Instant?,
    ): AddedPlanTask {
        val id = UUID.randomUUID().toString()
        val now = nowStamp()
        val isReminderRejected = remindAt != null && remindAt.isBefore(clock.instant())
        transactionRunner.run {
            taskDao.upsert(
                TaskEntity(
                    id = id,
                    title = title.trim(),
                    memo = memo?.trim()?.takeIf(String::isNotEmpty),
                    importance = IMPORTANCE_LOW,
                    estimatedMinutes = estimatedMinutes,
                    remindAt = remindAt?.takeUnless { isReminderRejected }?.toUtcIsoMillis(),
                    plannedFor = null,
                    plannedTime = null,
                    sortOrder = taskDao.nextSortOrder(null),
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            taskDao.setPlannedDateTime(id, day?.toString(), startTime?.toPlannedTimeKey(), now)
        }
        return AddedPlanTask(id, isReminderRejected)
    }

    override suspend fun placeTask(
        id: String,
        day: LocalDate,
        startTime: LocalTime?,
        estimatedMinutes: EstimatedMinutesWrite,
        reminder: ReminderMove,
        dropped: DroppedAtWrite,
    ): PlacedPlanTask? {
        val now = nowStamp()
        val start = startTime?.truncatedTo(ChronoUnit.MINUTES)
        return transactionRunner.run {
            val row = taskDao.getTask(id) ?: return@run null
            val droppedAtBefore = taskDao.getDroppedAt(id)
            taskDao.setPlannedDateTime(id, day.toString(), start?.toPlannedTimeKey(), now)
            val isReminderDropped = when (reminder) {
                ReminderMove.Shift -> shiftReminder(row, day, start, now)
                is ReminderMove.Set -> {
                    val remindAt = reminder.remindAt
                    // setSchedule과 같은 규칙 — 행의 값과 같으면 손대지 않은 알림이라 지났어도 둔다.
                    val isPast = remindAt != null && remindAt.isBefore(clock.instant()) &&
                        remindAt != row.remindAt.toInstantOrNull()
                    taskDao.setRemindAt(id, remindAt?.takeUnless { isPast }?.toUtcIsoMillis(), now)
                    isPast
                }
            }
            if (estimatedMinutes is EstimatedMinutesWrite.Set && estimatedMinutes.minutes != row.estimatedMinutes) {
                taskDao.setEstimatedMinutes(id, estimatedMinutes.minutes, editedAt = now, updatedAt = now)
            }
            when (dropped) {
                DroppedAtWrite.Stamp -> taskDao.setDroppedAt(id, now)
                DroppedAtWrite.Keep -> Unit
                is DroppedAtWrite.Set -> {
                    val value = dropped.droppedAt
                    if (value != null) taskDao.setDroppedAt(id, value) else taskDao.clearDroppedAt(id)
                }
            }
            PlacedPlanTask(
                isReminderDropped = isReminderDropped,
                startTimeBefore = row.plannedTime.toLocalTimeOrNull(),
                estimatedMinutesBefore = row.estimatedMinutes,
                remindAtBefore = row.remindAt.toInstantOrNull(),
                droppedAtBefore = droppedAtBefore,
            )
        }
    }

    private suspend fun shiftReminder(
        row: TaskEntity,
        day: LocalDate,
        startTime: LocalTime?,
        now: String,
    ): Boolean {
        val oldStart = row.startInstant() ?: return false
        val newStart = startTime?.let { day.atWallClock(it, clock.zone) } ?: return false
        val remindAt = row.remindAt.toInstantOrNull() ?: return false
        if (oldStart == newStart) return false
        val moved = remindAt.plus(Duration.between(oldStart, newStart))
        val isPast = moved.isBefore(clock.instant())
        taskDao.setRemindAt(row.id, moved.takeUnless { isPast }?.toUtcIsoMillis(), now)
        return isPast
    }

    private fun TaskEntity.startInstant(): Instant? {
        val date = plannedFor?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val time = plannedTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: return null
        return date.atWallClock(time, clock.zone)
    }

    override fun observeAnytimeCollapsed(): Flow<Boolean> = preferences.anytimeCollapsed

    override suspend fun setAnytimeCollapsed(collapsed: Boolean) =
        preferences.setAnytimeCollapsed(collapsed)

    override fun observeViewMode(): Flow<PlanViewMode> = preferences.viewMode

    override suspend fun setViewMode(mode: PlanViewMode) = preferences.setViewMode(mode)

    override fun observeCollapsedListSections(): Flow<Set<PlanListSection>> = preferences.collapsedListSections

    override suspend fun setListSectionCollapsed(section: PlanListSection, collapsed: Boolean) =
        preferences.setListSectionCollapsed(section, collapsed)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeExpandedTaskIds(): Flow<Set<String>> =
        preferences.expandedTaskIds
            .flatMapLatest { stored ->
                if (stored.isEmpty()) {
                    flowOf(emptySet())
                } else {
                    taskDao.observeActiveIdsAmong(stored.toList())
                        .retryOnError(crashReporter::recordException)
                        .map { it.toSet() }
                        .onEach { active -> removeExpanded(stored - active) }
                }
            }
            .distinctUntilChanged()

    private suspend fun removeExpanded(gone: Set<String>) {
        if (gone.isEmpty()) return
        runCatchingCancellable { preferences.removeExpandedTaskIds(gone) }
            .onFailure(crashReporter::recordException)
    }

    override suspend fun setTaskExpanded(taskId: String, expanded: Boolean) =
        preferences.setTaskExpanded(taskId, expanded)

    override suspend fun getTaskDetail(id: String): PlanTaskDetail? {
        val row = taskDao.getTask(id) ?: return null
        return row.toPlanTaskDetail(taskDao.observeSubtasks(id).first())
    }

    override suspend fun updateDetails(id: String, title: String, memo: String?, estimatedMinutes: Int?) {
        val now = nowStamp()
        taskDao.updateDetails(
            id = id,
            title = title,
            memo = memo,
            estimatedMinutes = estimatedMinutes,
            editedAt = now,
            updatedAt = now,
        )
    }

    override suspend fun updateSubtaskTitle(id: String, title: String) {
        val now = nowStamp()
        taskDao.updateTitle(id = id, title = title, editedAt = now, updatedAt = now)
    }

    override suspend fun setSubtaskDone(id: String, isDone: Boolean) {
        val now = nowStamp()
        taskDao.setStatus(
            id = id,
            status = if (isDone) STATUS_DONE else STATUS_ACTIVE,
            completedAt = if (isDone) now else null,
            updatedAt = now,
        )
        if (isDone) taskDao.completeParentIfSubtasksDone(subtaskId = id, completedAt = now, updatedAt = now)
    }

    override suspend fun addSubtask(parentId: String, title: String): String? {
        val parent = taskDao.getTask(parentId) ?: return null
        val id = UUID.randomUUID().toString()
        val now = nowStamp()
        taskDao.upsert(
            TaskEntity(
                id = id,
                title = title,
                importance = IMPORTANCE_LOW,
                status = STATUS_ACTIVE,
                parentId = parentId,
                // 부모가 서버에 없는데 자식만 올라가면 동기화가 실패한다 — 샘플 아래 행은 부모를 따른다.
                isSample = parent.isSample,
                // 날짜 없는 부모 아래 행은 할 일 탭처럼 논리적 오늘이다.
                plannedFor = parent.plannedFor ?: today().toString(),
                sortOrder = taskDao.nextSortOrder(parentId),
                createdAt = now,
                updatedAt = now,
            ),
        )
        return id
    }

    override suspend fun setSchedule(id: String, day: LocalDate?, startTime: LocalTime?, remindAt: Instant?): Boolean =
        setSchedules(listOf(PlanTaskSchedule(id, day, startTime, remindAt))).none { it.isReminderRejected }

    override suspend fun setSchedules(schedules: List<PlanTaskSchedule>): List<PlanScheduleChange> {
        val now = nowStamp()
        return transactionRunner.run {
            val nowInstant = clock.instant()
            schedules.mapNotNull { (id, day, startTime, remindAt) ->
                val row = taskDao.getTask(id) ?: return@mapNotNull null
                // Instant로 비교한다 — 채팅 적용이 쓴 remind_at은 밀리초 표기로 정규화돼 있지 않을 수 있다.
                val remindAtBefore = row.remindAt.toInstantOrNull()
                // 저장된 값과 같으면 손대지 않은 알림이다 — 지난 시각이어도 거절하지 않는다.
                val isRejected = remindAt != null && remindAt.isBefore(nowInstant) && remindAt != remindAtBefore
                taskDao.setPlannedDateTime(id, day?.toString(), startTime?.toPlannedTimeKey(), now)
                taskDao.setRemindAt(id, remindAt?.toUtcIsoMillis().takeUnless { isRejected }, now)
                PlanScheduleChange(
                    before = PlanTaskSchedule(
                        id,
                        row.plannedFor?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                        row.plannedTime.toLocalTimeOrNull(),
                        remindAtBefore,
                    ),
                    isReminderRejected = isRejected,
                )
            }
        }
    }

    override suspend fun delete(id: String) {
        val now = nowStamp()
        taskDao.softDeleteWithSubtasks(id, deletedAt = now, updatedAt = now)
    }

    override suspend fun deleteAll(ids: List<String>): PlanDeletion {
        val now = nowStamp()
        val deleted = transactionRunner.run {
            ids.filter { taskDao.getTask(it) != null }
                .onEach { taskDao.softDeleteWithSubtasks(it, deletedAt = now, updatedAt = now) }
        }
        return PlanDeletion(deleted, now)
    }

    override suspend fun restoreAll(ids: List<String>, deletedAt: String): Int {
        val now = nowStamp()
        return transactionRunner.run {
            ids.filter { taskDao.getTaskIncludingDeleted(it)?.deletedAt == deletedAt }
                .onEach { taskDao.restoreSoftDeleted(it, deletedAt = deletedAt, updatedAt = now) }
                .size
        }
    }

    private fun nowStamp(): String = Instant.now(clock).toUtcIsoMillis()
}
