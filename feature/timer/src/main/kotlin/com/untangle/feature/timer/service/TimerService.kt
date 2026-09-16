package com.untangle.feature.timer.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import com.untangle.feature.timer.data.TimerSessionHolder
import com.untangle.feature.timer.data.repository.TimerSessionStore
import com.untangle.feature.timer.data.repository.TimerTaskRepository
import com.untangle.feature.timer.domain.model.TimerMode
import com.untangle.feature.timer.domain.model.TimerPhase
import com.untangle.feature.timer.domain.model.TimerSession
import com.untangle.feature.timer.domain.model.isPaused
import com.untangle.feature.timer.domain.model.pausedAt
import com.untangle.feature.timer.domain.model.phase
import com.untangle.feature.timer.domain.model.remainingMillis
import com.untangle.feature.timer.domain.model.resumedAt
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
 * 화면이 닫히는 것은 내려가는 조건이 아니다. 세션 상태의 소유자는 [TimerSessionHolder]다.
 */
@AndroidEntryPoint
internal class TimerService : Service() {

    @Inject lateinit var holder: TimerSessionHolder

    @Inject lateinit var store: TimerSessionStore

    @Inject lateinit var tasks: TimerTaskRepository

    @Inject lateinit var notifier: TimerNotifier

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null
    private var title: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scope.launch { handle(intent) }
        return START_NOT_STICKY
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
        val session = holder.session.value ?: return dismiss()
        when (intent?.action) {
            ACTION_RESTORE -> restoreSession(session)
            ACTION_PAUSE -> applySession(session.pausedAt(SystemClock.elapsedRealtime()))
            ACTION_RESUME -> applySession(session.resumedAt(SystemClock.elapsedRealtime()))
            ACTION_FINISH -> stopSession()
        }
    }

    /** 되살아난 세션은 제목을 다시 읽어야 한다 — 알림 제목은 서비스 인스턴스와 함께 사라졌다. */
    private suspend fun restoreSession(session: TimerSession) {
        // 그 사이 지워진 할 일은 제목을 댈 수 없어 세션을 버린다.
        val task = tasks.getTask(session.taskId) ?: return stopSession()
        title = task.title
        val now = SystemClock.elapsedRealtime()
        ServiceCompat.startForeground(
            this,
            TIMER_NOTIFICATION_ID,
            notifier.build(title, session.remainingMillis(now), session.phase(now)),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        applySession(session)
    }

    private suspend fun start(taskId: String, durationMillis: Long, mode: TimerMode) {
        val task = tasks.getTask(taskId)
        if (task == null || durationMillis <= 0L) {
            // 돌던 세션이 있으면 그대로 둔다 — 시작에 실패했다고 살아 있는 세션을 내리지 않는다.
            if (holder.session.value == null) dismiss()
            return
        }
        title = task.title
        val now = SystemClock.elapsedRealtime()
        // 세션은 한 번에 하나다 — 살아 있던 세션은 여기서 버려진다.
        val session = TimerSession(
            id = UUID.randomUUID().toString(),
            taskId = taskId,
            mode = mode,
            endsAtElapsed = now + durationMillis,
            startedAt = Instant.now(),
            plannedMillis = durationMillis,
        )
        // 승격이 늦으면 시스템이 프로세스를 죽인다(제한 시간은 기기·버전마다 다르다) — 저장·틱보다 먼저 올린다.
        ServiceCompat.startForeground(
            this,
            TIMER_NOTIFICATION_ID,
            notifier.build(title, durationMillis, session.phase(now)),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        applySession(session)
    }

    private suspend fun applySession(session: TimerSession) {
        val now = SystemClock.elapsedRealtime()
        holder.set(session, now)
        store.save(session, now)
        if (session.isPaused) {
            ticker?.cancel()
            notifier.show(title, session.remainingMillis(now), session.phase(now))
        } else {
            runTicker()
        }
    }

    private fun runTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                val session = holder.session.value ?: return@launch
                val now = SystemClock.elapsedRealtime()
                // 화면의 초 단위 갱신이 이 틱을 타고 간다.
                holder.tick(now)
                val remaining = session.remainingMillis(now)
                if (remaining == 0L) {
                    // 이 잡이 자기 자신을 취소하지 않도록 참조를 먼저 비운다.
                    ticker = null
                    // 휴식은 스스로 끝나고, 포모는 완료 상태로 남아 사용자가 고를 네 갈래를 기다린다.
                    if (session.mode == TimerMode.BREAK) stopSession()
                    else notifier.show(title, 0L, TimerPhase.FINISHED)
                    return@launch
                }
                notifier.show(title, remaining, session.phase(now))
                delay(remaining.coerceAtMost(TICK_MILLIS))
            }
        }
    }

    /** 저장된 행을 먼저 지우고 나서 내려간다 — 순서가 바뀌면 `onDestroy`가 지우기를 취소한다. */
    private suspend fun stopSession() {
        ticker?.cancel()
        holder.set(null, SystemClock.elapsedRealtime())
        store.clear()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun Intent.mode(): TimerMode =
        if (getStringExtra(EXTRA_MODE) == TimerMode.BREAK.name) TimerMode.BREAK
        else TimerMode.POMODORO

    /**
     * 세션이 없을 때의 정리 — 저장된 세션은 건드리지 않는다(아직 복원되지 않았을 수 있다).
     *
     * 승격했다가 곧바로 내리는 이유는 진입이 전부 `startForegroundService`이기 때문이다.
     * 한 번도 승격하지 않은 채 내려가면 시스템이 `ForegroundServiceDidNotStartInTimeException`으로
     * 앱을 죽인다 — 제한 시간을 기다리는 것이 아니라 내려가는 그 자리에서 죽인다.
     */
    private fun dismiss() {
        ServiceCompat.startForeground(
            this,
            TIMER_NOTIFICATION_ID,
            notifier.build(title, remainingMillis = 0L, TimerPhase.READY),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        notifier.cancel()
        stopSelf()
    }
}
