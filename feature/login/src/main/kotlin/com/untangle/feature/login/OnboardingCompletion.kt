package com.untangle.feature.login

import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.install.InstallPreferencesDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 완료 대기가 켜진 뒤 사용자가 직접 만든 첫 할 일을 `tasks`에서 관찰해 온보딩 완료를 설치당 한 번
 * 보낸다. 생성 경로를 보지 않으므로 어느 피처가 행을 쓰든 같이 센다.
 */
@Singleton
class OnboardingCompletion internal constructor(
    private val install: InstallPreferencesDataSource,
    private val taskDao: TaskDao,
    private val analytics: AnalyticsHelper,
    private val attributionTracker: AttributionTracker,
    private val crashReporter: CrashReporter,
    private val scope: CoroutineScope,
    private val clock: Clock,
) {

    @Inject
    internal constructor(
        install: InstallPreferencesDataSource,
        taskDao: TaskDao,
        analytics: AnalyticsHelper,
        attributionTracker: AttributionTracker,
        crashReporter: CrashReporter,
    ) : this(
        install = install,
        taskDao = taskDao,
        analytics = analytics,
        attributionTracker = attributionTracker,
        crashReporter = crashReporter,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        clock = Clock.systemDefaultZone(),
    )

    private val started = AtomicBoolean(false)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            // 전송 기록이 대기 값을 null로 바꾸므로 collectLatest로 받으면 완료 처리가 자기 블록을 취소한다.
            // 실패는 이 프로세스에서 다시 시도하지 않는다 — 판정이 상태라 다음 콜드 스타트가 이어받는다.
            runCatchingCancellable {
                val since = install.onboardingPendingSince.filterNotNull().first()
                taskDao.observeOwnTaskCreatedAfter(since).first { it }
                // 이벤트 전에 기록한다 — 사이에 죽으면 1회 누락이고, 반대 순서면 중복이다.
                install.markOnboardingCompleted()
                analytics.logEvent(
                    EVENT_ONBOARDING_COMPLETED,
                    mapOf(PARAM_ELAPSED_MS to clock.millis() - Instant.parse(since).toEpochMilli()),
                )
                attributionTracker.trackTutorialCompleted()
            }.onFailure { crashReporter.recordException(it) }
        }
    }
}

// feature:onboarding의 채팅 온보딩과 같은 wire 이름이다 — 한쪽만 바꾸면 GA4에서 합쳐지지 않는다.
private const val EVENT_ONBOARDING_COMPLETED = "onboarding_completed"
private const val PARAM_ELAPSED_MS = "elapsed_ms"
