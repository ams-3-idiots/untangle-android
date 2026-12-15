package com.untangle.feature.widget.domain.repository

import com.untangle.feature.widget.domain.model.WidgetTask
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** 위젯이 `tasks` 를 읽는 유일한 자리. 위젯은 이 표에 새 행을 만들지 않는다. 어느 날을 읽을지는 호출자가 정한다. */
internal interface WidgetTasksRepository {

    fun observeDayPlan(day: LocalDate): Flow<List<WidgetTask>>

    fun observeInbox(): Flow<List<WidgetTask>>

    /** 위젯을 그리기 직전의 한 번 읽기. 읽기가 실패하면 던진다. */
    suspend fun loadDayPlan(day: LocalDate): List<WidgetTask>

    suspend fun loadInbox(): List<WidgetTask>

    suspend fun markDayPlanTaskDone(id: String, day: LocalDate): Boolean

    suspend fun markInboxTaskDone(id: String): Boolean
}
