package com.untangle.feature.widget

import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.WidgetTaskRow
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** 위젯이 `tasks` 를 읽는 유일한 자리. 위젯은 이 표에 새 행을 만들지 않는다. */
@Singleton
internal class WidgetTasksRepository internal constructor(
    private val taskDao: TaskDao,
    private val clock: Clock,
) {

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(taskDao: TaskDao) : this(taskDao, Clock.systemDefaultZone())

    /**
     * `tasks` 가 바뀔 때마다 방출한다. 갱신 관찰자는 이 방출을 **변경 신호로만** 쓴다 — 무엇이
     * 바뀌었는지는 위젯이 다시 그려질 때 [load] 가 새로 읽는다. 날짜 키는 구독 시점에 고정되지만
     * Room 의 무효화는 테이블 단위라 어떤 `tasks` 쓰기에도 발화한다.
     */
    fun observe(limit: Int): Flow<WidgetTasks> =
        taskDao.observeWidgetTasks(logicalTodayKey(clock), limit).map { it.toWidgetTasks() }

    /** 위젯을 그리기 직전의 한 번 읽기 — 날짜 키는 이 호출 시점의 논리적 오늘이다. */
    suspend fun load(limit: Int): WidgetTasks = observe(limit).first()
}

private fun List<WidgetTaskRow>.toWidgetTasks(): WidgetTasks = WidgetTasks(
    rows = map { WidgetTask(id = it.id, title = it.title, remindAt = it.remindAt?.toInstantOrNull()) },
    // 결과가 비면 개수를 실어 올 행도 없다 — 목록과 개수가 같은 술어를 쓰므로 그때는 0 이다.
    remainingCount = firstOrNull()?.remainingCount ?: 0,
)

/** 한 행의 깨진 값이 목록 전체를 못 그리게 두지 않는다. */
private fun String.toInstantOrNull(): Instant? = runCatching { Instant.parse(this) }.getOrNull()
