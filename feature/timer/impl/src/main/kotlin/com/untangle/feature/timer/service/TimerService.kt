package com.untangle.feature.timer.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.timer.logFocusStarted
import com.untangle.feature.timer.logFocusEnded
import com.untangle.feature.timer.domain.repository.FocusActivityRepository
import com.untangle.feature.timer.domain.repository.FocusRecordRepository
import com.untangle.feature.timer.domain.repository.SessionRepository
import com.untangle.feature.timer.domain.repository.TaskRepository
import com.untangle.feature.timer.notification.TIMER_NOTIFICATION_ID
import com.untangle.feature.timer.notification.TimerNotifier
import com.untangle.feature.timer.domain.model.FocusSegment
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerPhase
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.domain.model.displaySeconds
import com.untangle.feature.timer.domain.model.isPaused
import com.untangle.feature.timer.domain.model.pausedAt
import com.untangle.feature.timer.domain.model.phase
import com.untangle.feature.timer.domain.model.remainingMillis
import com.untangle.feature.timer.domain.model.resumedAt
import com.untangle.feature.timer.domain.model.segmentConfirmedAt
import com.untangle.feature.timer.domain.model.segmentRecord
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

private const val TICK_MILLIS = 1_000L

/**
 * 세션 수명의 앵커. 세션이 시작될 때 foreground로 올라가고 끝나거나 버려질 때 내려간다 —
 * 화면이 닫히는 것은 내려가는 조건이 아니다. 세션 상태의 소유자는 프로세스 범위의 `data/local`이고,
 * 서비스는 [SessionRepository]를 거쳐 쓴다.
 */
@AndroidEntryPoint
internal class TimerService : Service() {

    @Inject lateinit var sessionRepository: SessionRepository

    @Inject lateinit var taskRepository: TaskRepository

    @Inject lateinit var focusRecordRepository: FocusRecordRepository

    @Inject lateinit var focusActivityRepository: FocusActivityRepository

    @Inject lateinit var notifier: TimerNotifier

    @Inject lateinit var analytics: AnalyticsHelper

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null
    private var title: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        enterForeground()
        scope.launch { sessionRepository.withSessionLock { handle(intent) } }
        return START_NOT_STICKY
    }

    /**
     * 진입이 전부 `startForegroundService`라 어느 분기로 끝나든 한 번은 승격해야 한다 — 승격 없이
     * 내려가면 시스템이 내려가는 그 자리에서 앱을 죽인다. 분기를 모른 채 부르므로 지금 아는 값으로
     * 만들고, 뒤따르는 [applySession]이 내용을 채우거나 [dismiss]가 거둔다.
     */
    private fun enterForeground() {
        val session = sessionRepository.session.value
        val now = SystemClock.elapsedRealtime()
        ServiceCompat.startForeground(
            this,
            TIMER_NOTIFICATION_ID,
            notifier.build(title, session?.displaySeconds(now) ?: 0L, session.phase(now)),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun handle(intent: Intent?) {
        if (intent?.action == ACTION_START) {
            start(
                taskId = intent.getStringExtra(EXTRA_TASK_ID).orEmpty(),
                durationMillis = intent.getLongExtra(EXTRA_DURATION_MILLIS, 0L),
                mode = intent.mode(),
            )
            return
        }
        // 세션이 없는데 들어온 액션은 서비스가 내려간 뒤 남은 알림이다.
        val session = sessionRepository.session.value ?: return dismiss()
        when (intent?.action) {
            ACTION_PAUSE -> applySession(session.pausedAt(SystemClock.elapsedRealtime()))
            ACTION_RESUME -> applySession(session.resumedAt(SystemClock.elapsedRealtime()))
            ACTION_FINISH -> stopSession()
        }
    }

    private suspend fun start(taskId: String, durationMillis: Long, mode: TimerMode) {
        val task = taskRepository.getTask(taskId)
        // 스톱워치에는 정한 시간이 없다 — 길이 검사는 끝이 정해진 모드에만 건다.
        val planned = durationMillis.takeIf { mode != TimerMode.STOPWATCH }
        if (task == null || (planned != null && planned <= 0L)) {
            // 돌던 세션이 있으면 그대로 둔다 — 시작에 실패했다고 살아 있는 세션을 내리지 않는다.
            if (sessionRepository.session.value == null) dismiss()
            return
        }
        finishFocus("replaced")
        title = task.title
        val now = SystemClock.elapsedRealtime()
        // 세션은 한 번에 하나다 — 살아 있던 세션은 여기서 버려진다.
        val session = TimerSession(
            mode = mode,
            anchorElapsed = if (planned == null) now else now + planned,
            plannedMillis = planned,
            // 휴식은 집중한 시간이 아니라 구간을 만들지 않는다.
            segment = if (mode == TimerMode.BREAK) {
                null
            } else {
                FocusSegment(
                    sessionId = UUID.randomUUID().toString(),
                    rootTaskId = taskId,
                    isSample = task.isSample,
                    startedAtElapsed = now,
                    startedAt = Instant.now(),
                )
            },
        )
        applySession(session)
        analytics.logFocusStarted(session, task.estimatedMinutes)
    }

    private suspend fun applySession(session: TimerSession) {
        val now = SystemClock.elapsedRealtime()
        sessionRepository.set(session, now)
        focusActivityRepository.setFocusing(session.phase(now) == TimerPhase.RUNNING)
        if (session.isPaused) {
            ticker?.cancel()
            notifier.show(title, session.displaySeconds(now), session.phase(now))
        } else {
            runTicker()
        }
    }

    private fun runTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                val waitMillis = sessionRepository.withSessionLock {
                    val session = sessionRepository.session.value ?: return@withSessionLock null
                    val now = SystemClock.elapsedRealtime()
                    sessionRepository.tick(now)
                    if (session.plannedMillis == null) {
                        notifier.show(title, session.displaySeconds(now), session.phase(now))
                        return@withSessionLock TICK_MILLIS
                    }
                    val remaining = session.remainingMillis(now)
                    if (remaining == 0L) {
                        ticker = null
                        if (session.mode == TimerMode.BREAK) {
                            stopSession()
                        } else {
                            val at = Instant.now().minusMillis(now - session.anchorElapsed)
                            session.segmentRecord(null, session.anchorElapsed, at)
                                ?.let { focusRecordRepository.save(it) }
                            sessionRepository.set(session.segmentConfirmedAt(session.anchorElapsed, at), now)
                            focusActivityRepository.setFocusing(false)
                            notifier.show(title, 0L, TimerPhase.FINISHED)
                        }
                        return@withSessionLock null
                    }
                    notifier.show(title, session.displaySeconds(now), session.phase(now))
                    remaining.coerceAtMost(TICK_MILLIS)
                } ?: return@launch
                delay(waitMillis)
            }
        }
    }

    private suspend fun stopSession() {
        finishFocus("stopped")
        sessionRepository.set(null, SystemClock.elapsedRealtime())
        focusActivityRepository.setFocusing(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun finishFocus(reason: String) {
        ticker?.cancel()
        val session = sessionRepository.session.value ?: return
        val now = SystemClock.elapsedRealtime()
        val finished = session.phase(now) == TimerPhase.FINISHED
        val end = if (finished) session.anchorElapsed else now
        val at = Instant.now().minusMillis(now - end)
        session.segmentRecord(null, end, at)?.let { focusRecordRepository.save(it) }
        sessionRepository.set(session.segmentConfirmedAt(end, at), now)
        analytics.logFocusEnded(session, if (finished) "elapsed" else reason)
    }

    private fun Intent.mode(): TimerMode =
        TimerMode.entries.firstOrNull { it.name == getStringExtra(EXTRA_MODE) } ?: TimerMode.POMODORO

    private fun dismiss() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        notifier.cancel()
        stopSelf()
    }
}
