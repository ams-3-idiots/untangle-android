package com.untangle.feature.notification

import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

private const val STATUS_ACTIVE = "active"

/**
 * 시스템 알람 예약표를 `tasks` 의 현재 상태와 리마인더 토글에 맞춘다. 행 판정 입력은 `tasks` 컬럼뿐이라
 * 어느 피처가 행을 쓰든 같은 방식으로 예약된다.
 */
@Singleton
class TaskReminders internal constructor(
    private val taskDao: TaskDao,
    private val settings: SettingsPreferencesDataSource,
    private val alarms: TaskAlarmScheduler,
    private val scope: CoroutineScope,
) {

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
        taskDao: TaskDao,
        settings: SettingsPreferencesDataSource,
        alarms: TaskAlarmScheduler,
    ) : this(
        taskDao = taskDao,
        settings = settings,
        alarms = alarms,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    private val started = AtomicBoolean(false)

    /**
     * `tasks` 와 리마인더 토글 관찰을 켠다 — **컴포지션 루트가 부른다**. 두 스트림 모두 구독 시 현재
     * 값을 한 번 방출하므로 "켜질 때 한 번"이 그것으로 성립한다. 두 번째 호출부터는 무시된다(중복
     * 수집은 방출마다 예약을 두 번 건다).
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            combine(taskDao.observeRemindable(), settings.reminderEnabled) { rows, enabled ->
                sync(rows, enabled)
            }.collect()
        }
    }

    internal suspend fun resync() =
        sync(taskDao.observeRemindable().first(), settings.reminderEnabled.first())

    internal fun resyncAsync(onDone: () -> Unit) {
        scope.launch {
            try {
                resync()
            } finally {
                onDone()
            }
        }
    }

    /**
     * 토글이 꺼져 있으면 예약 대상이 없다 — 전부 취소하되 `remind_at` 은 건드리지 않아, 다시 켜면
     * 정해 둔 시각이 그대로 살아난다.
     */
    private fun sync(rows: List<TaskEntity>, reminderEnabled: Boolean) {
        val now = utcNowIsoMillis()
        rows.forEach { row ->
            val at = if (reminderEnabled) row.alarmAtOrNull(now) else null
            if (at == null) alarms.cancel(row.id) else alarms.schedule(row.id, at)
        }
    }
}

/**
 * 게시 시점에도 유효한 조건만 담는다 — "미래인가"는 여기 없다. 알람이 울린 시점에는 `remind_at` 이
 * 이미 과거라, 게시 직전 재검사가 그 조건까지 보면 모든 게시가 걸러진다.
 */
internal fun TaskEntity.isRemindable(): Boolean =
    status == STATUS_ACTIVE && deletedAt == null && parentId == null && remindAt != null

/**
 * 대상은 `observeRemindable()` 이 주는 **모든 행**이다 — 상태나 삭제 여부로 먼저 걸러내면 완료된
 * 행의 알람이 취소되지 않는다. 반대로 행 자체가 결과에서 사라지면(시각 제거·계정 초기화) 여기엔
 * 취소 대상이 없고, 남은 알람은 게시 직전 재검사가 거른다.
 *
 * [now] 와의 비교는 파싱 없이 문자열로 한다 — 이 컬럼 포맷은 사전순 = 시간순이다.
 */
private fun TaskEntity.alarmAtOrNull(now: String): Long? {
    if (!isRemindable()) return null
    val at = remindAt ?: return null
    if (at <= now) return null
    // 한 행의 깨진 값이 그 패스 전체의 예약을 못 걸게 두지 않는다.
    return runCatching { Instant.parse(at).toEpochMilli() }.getOrNull()
}
