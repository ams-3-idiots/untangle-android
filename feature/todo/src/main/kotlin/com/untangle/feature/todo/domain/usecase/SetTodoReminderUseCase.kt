package com.untangle.feature.todo.domain.usecase

import com.untangle.core.common.time.DAY_START_HOUR
import com.untangle.core.common.time.logicalToday
import com.untangle.feature.todo.domain.repository.TodoRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import javax.inject.Inject

/**
 * 시트에서 고른 벽시계 시각을 인스턴트로 바꿔 저장한다. 호출자는 **상위 할 일**의 상세 시트뿐 —
 * `parent_id`가 있는 행의 알림 시각은 뜻이 미결정이라 이 경로로 들어오면 안 된다.
 */
internal class SetTodoReminderUseCase(
    private val repository: TodoRepository,
    private val clock: Clock,
) {
    /** Hilt는 기본값 파라미터를 채우지 못한다 — 주입 진입점은 시계 없는 이 생성자다. */
    @Inject
    constructor(repository: TodoRepository) : this(repository, Clock.systemDefaultZone())

    /** @return 저장 여부. 지난 시각은 예약할 것이 없어 저장하지 않고 `false`. */
    suspend operator fun invoke(id: String, at: LocalTime?): Boolean {
        if (at == null) {
            repository.setRemindAt(id, null)
            return true
        }
        // 홈은 `planned_for = logicalTodayKey()`인 행만 보여 주므로 이 할 일의 배정일 = 논리적 오늘.
        val logicalDay = logicalToday(clock)
        // 논리적 하루가 04:00에 끊겨, 그 앞 시각은 달력상 다음 날이다.
        val date = if (at.hour < DAY_START_HOUR) logicalDay.plusDays(1) else logicalDay
        val remindAt = date.atTime(at).atZone(clock.zone).toInstant()
        if (remindAt.isBefore(Instant.now(clock))) return false
        repository.setRemindAt(id, remindAt)
        return true
    }
}
