package com.untangle.feature.notification

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.untangle.core.common.coroutines.ApplicationScope
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.retryOnError
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

private const val STATUS_ACTIVE = "active"

/**
 * 시스템 알람 예약표를 `tasks` 의 현재 상태와 리마인더 토글에 맞춘다. 행 판정 입력은 `tasks` 컬럼뿐이라
 * 어느 피처가 행을 쓰든 같은 방식으로 예약된다.
 */
@Singleton
class TaskReminders @Inject internal constructor(
    private val taskDao: TaskDao,
    private val settings: SettingsPreferencesDataSource,
    private val alarms: TaskAlarmScheduler,
    @ApplicationScope private val scope: CoroutineScope,
    private val analytics: AnalyticsHelper,
    private val crashReporter: CrashReporter,
) {

    private val started = AtomicBoolean(false)
    private val syncMutex = Mutex()
    // 행이 목록에서 사라진 뒤의 취소 이벤트도 샘플 여부를 싣도록 예약 시점의 값을 함께 둔다.
    private val scheduled = mutableMapOf<String, Scheduled>()
    private val _reminderState = MutableStateFlow<ReminderState?>(null)

    /** 마지막 재동기화가 실제로 건 예약. 그 재동기화가 실패했으면 null이다 — 실패를 "예약 없음"으로 읽지 않는다. */
    internal val reminderState: StateFlow<ReminderState?> = _reminderState.asStateFlow()

    /**
     * `tasks` 와 리마인더 토글 관찰을 켠다 — **컴포지션 루트가 부른다**. 두 스트림 모두 구독 시 현재
     * 값을 한 번 방출하므로 "켜질 때 한 번"이 그것으로 성립한다. 두 번째 호출부터는 무시된다(중복
     * 수집은 방출마다 예약을 두 번 건다).
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            combine(
                taskDao.observeRemindable().retryOnError(crashReporter::recordException),
                settings.reminderEnabled,
            ) { rows, enabled ->
                sync(rows, enabled)
            }.collect()
        }
    }

    // goAsync 수신자가 끝나지 않게 되므로 retryOnError 를 붙이지 않는다.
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
    private suspend fun sync(rows: List<TaskEntity>, reminderEnabled: Boolean) = syncMutex.withLock {
        try {
            reschedule(rows, reminderEnabled)
        } catch (error: Throwable) {
            _reminderState.value = null
            throw error
        }
        val zone = ZoneId.systemDefault()
        _reminderState.value = ReminderState(
            enabled = reminderEnabled,
            scheduledDays = scheduled.values
                .map { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate().toString() }
                .distinct()
                .sorted(),
        )
    }

    private fun reschedule(rows: List<TaskEntity>, reminderEnabled: Boolean) {
        val now = utcNowIsoMillis()
        val nowMillis = Instant.parse(now).toEpochMilli()
        val byId = rows.associateBy { it.id }
        val cancelled = mutableSetOf<String>()
        scheduled.toMap().forEach { (id, entry) ->
            val at = entry.at
            val row = byId[id]
            val retained = reminderEnabled && row?.isRemindable() == true &&
                row.remindAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } == at
            if (!retained) {
                alarms.cancel(id)
                cancelled += id
                if (at > nowMillis) {
                    analytics.logReminderSchedule(id, entry.isSample, at, scheduled = false)
                }
                scheduled.remove(id)
            }
        }
        rows.forEach { row ->
            val at = if (reminderEnabled) row.alarmAtOrNull(now) else null
            if (at == null) {
                if (row.id !in cancelled) {
                    alarms.cancel(row.id)
                    row.remindAt?.let { stamp ->
                        val previous = runCatching { Instant.parse(stamp).toEpochMilli() }.getOrNull()
                        if (previous != null && previous > nowMillis) {
                            analytics.logReminderSchedule(row.id, row.isSample, previous, scheduled = false)
                        }
                    }
                }
            } else {
                alarms.schedule(row.id, at)
                if (scheduled[row.id]?.at != at) analytics.logReminderSchedule(row.id, row.isSample, at, scheduled = true)
                scheduled[row.id] = Scheduled(at, row.isSample)
            }
        }
        scheduled.entries.removeAll { it.value.at <= nowMillis }
    }

    private data class Scheduled(val at: Long, val isSample: Boolean)
}

internal data class ReminderState(val enabled: Boolean, val scheduledDays: List<String>)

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
