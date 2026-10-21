package com.untangle.feature.notification

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.cache.StoreResetException
import com.untangle.core.common.time.atWallClock
import com.untangle.core.common.time.logicalToday
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 알람이 울린 뒤의 판정과 발화. `BroadcastReceiver`를 유닛 테스트로 돌릴 수 없어 수신자는 배선만
 * 하고 내용은 여기 있다.
 */
@Singleton
internal class ReminderPublisher(
    private val taskDao: TaskDao,
    private val notifier: ReminderNotifier,
    private val analytics: AnalyticsHelper,
    private val scope: CoroutineScope,
    private val crashReporter: CrashReporter,
    private val clock: Clock = Clock.systemDefaultZone(),
) {

    @Inject
    constructor(
        taskDao: TaskDao,
        notifier: ReminderNotifier,
        analytics: AnalyticsHelper,
        crashReporter: CrashReporter,
    ) : this(
        taskDao = taskDao,
        notifier = notifier,
        analytics = analytics,
        crashReporter = crashReporter,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    /**
     * 행을 다시 읽는 것이 취소가 누락된 알람과 계정 초기화 뒤 남은 알람의 최종 방어선이다. 삭제된
     * 행은 `getTask`의 soft delete 가드로 null 로 온다.
     */
    suspend fun publish(taskId: String, scheduledAtMillis: Long) {
        val row = taskDao.getTask(taskId) ?: return
        if (!row.isRemindable()) return
        val remindAt = row.remindAt ?: return
        val remindInstant = Instant.parse(remindAt)
        if (remindInstant.toEpochMilli() != scheduledAtMillis) return
        if (notifier.notify(row.id, row.title, remindInstant, startOf(row, remindInstant), row.isSample)) {
            analytics.logReminderShown(row.id, row.isSample, delaySecondsSince(remindAt), remindAt)
        } else {
            analytics.logEvent("reminder_blocked", mapOf(
                "task_id" to row.id,
                "is_sample" to row.isSample,
                "reservation_id" to reminderReservationId(row.id, remindAt),
                "reason" to "notifications_disabled",
            ))
        }
    }

    fun publishAsync(taskId: String, scheduledAtMillis: Long, onDone: () -> Unit) {
        scope.launch {
            try {
                publish(taskId, scheduledAtMillis)
            } catch (failure: StoreResetException) {
                crashReporter.recordException(failure)
            } finally {
                onDone()
            }
        }
    }

    private fun startOf(row: TaskEntity, remindAt: Instant): ReminderStart? {
        val date = row.plannedFor?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        val time = row.plannedTime?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: return null
        val at = date.atWallClock(time, clock.zone)
        val lead = Duration.between(remindAt.truncatedTo(ChronoUnit.MINUTES), at).toMinutes()
        if (lead !in 0..MINUTES_PER_DAY.toLong()) return null
        return ReminderStart(time, lead.toInt(), isTomorrow = date == logicalToday(clock).plusDays(1))
    }

    /** 깨진 값 하나가 이미 게시된 알림의 계측을 크래시로 바꾸지 않게 한다. 이른 게시는 0. */
    private fun delaySecondsSince(remindAt: String): Long {
        val at = runCatching { Instant.parse(remindAt).toEpochMilli() }.getOrNull() ?: return 0
        return ((System.currentTimeMillis() - at) / 1000).coerceAtLeast(0)
    }
}
