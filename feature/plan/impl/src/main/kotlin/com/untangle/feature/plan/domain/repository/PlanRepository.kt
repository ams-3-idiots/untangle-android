package com.untangle.feature.plan.domain.repository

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
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow

internal interface PlanRepository {

    fun today(): LocalDate

    /** 상위 할 일은 할 일 탭 순서(활성 → 완료)로 낸다. 언제든지 줄이 이 순서를 그대로 쓴다. */
    fun observeDay(day: LocalDate): Flow<List<PlanTask>>

    fun observeDaysWithTasks(from: LocalDate, to: LocalDate): Flow<Set<LocalDate>>

    suspend fun setDone(taskId: String, plannedFor: LocalDate, isDone: Boolean): Boolean

    suspend fun addTask(
        title: String,
        memo: String?,
        day: LocalDate?,
        startTime: LocalTime?,
        estimatedMinutes: Int?,
        remindAt: Instant?,
    ): AddedPlanTask

    /** 행이 없으면 아무것도 쓰지 않고 null이다. */
    suspend fun placeTask(
        id: String,
        day: LocalDate,
        startTime: LocalTime?,
        estimatedMinutes: EstimatedMinutesWrite,
        reminder: ReminderMove,
        dropped: DroppedAtWrite,
    ): PlacedPlanTask?

    fun observeAnytimeCollapsed(): Flow<Boolean>

    suspend fun setAnytimeCollapsed(collapsed: Boolean)

    fun observeViewMode(): Flow<PlanViewMode>

    suspend fun setViewMode(mode: PlanViewMode)

    fun observeCollapsedListSections(): Flow<Set<PlanListSection>>

    suspend fun setListSectionCollapsed(section: PlanListSection, collapsed: Boolean)

    /** 저장된 id 가운데 지금 active이고 지워지지 않은 할 일만 낸다. 그렇지 않은 id는 저장에서도 뺀다. */
    fun observeExpandedTaskIds(): Flow<Set<String>>

    suspend fun setTaskExpanded(taskId: String, expanded: Boolean)

    /** 타임라인에 그려지는 부모 행(active·done)만 돌려준다 — 지워졌거나 보관된 행, 하위 행은 null이다. */
    suspend fun getTaskDetail(id: String): PlanTaskDetail?

    suspend fun updateDetails(id: String, title: String, memo: String?, estimatedMinutes: Int?)

    suspend fun updateSubtaskTitle(id: String, title: String)

    /** 완료로 쓰면 그 부모의 살아 있는 하위가 모두 done일 때 부모도 done이 된다. */
    suspend fun setSubtaskDone(id: String, isDone: Boolean)

    /** @return 새 하위 행의 id, 부모가 없으면 null. */
    suspend fun addSubtask(parentId: String, title: String): String?

    /** @return false면 [remindAt]이 지난 시각이라 알림을 null로 썼다(기존 알림도 지워진다). */
    suspend fun setSchedule(id: String, day: LocalDate?, startTime: LocalTime?, remindAt: Instant?): Boolean

    /**
     * 같은 입력이면 todo `TodoRepository.setSchedules`와 같은 값을 남긴다. `day`가 `null`이면 `startTime`도 `null`이어야 한다.
     * 저장된 값과 다른 지난 알림만 null로 쓴다. 같은 트랜잭션에서 읽은 쓰기 전 일정을 행마다 돌려주고, 없는 행은 건너뛴다.
     */
    suspend fun setSchedules(schedules: List<PlanTaskSchedule>): List<PlanScheduleChange>

    suspend fun delete(id: String)

    suspend fun deleteAll(ids: List<String>): PlanDeletion

    /** [deleteAll]이 돌려준 [deletedAt]으로 지운 행만 되살리고, 되살린 할 일 수를 돌려준다. */
    suspend fun restoreAll(ids: List<String>, deletedAt: String): Int
}
