package com.untangle.feature.login

import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.datastore.install.InstallPreferencesDataSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingCompletionTest {

    private val pendingSince = MutableStateFlow<String?>(null)
    private val install: InstallPreferencesDataSource = mockk(relaxed = true) {
        every { onboardingPendingSince } returns pendingSince
    }
    private val taskDao: TaskDao = mockk {
        every { observeOwnTaskCreatedAfter(any()) } returns flowOf(false, true, true)
    }
    private val analytics: AnalyticsHelper = mockk(relaxed = true)
    private val attributionTracker: AttributionTracker = mockk(relaxed = true)
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val clock = Clock.fixed(Instant.parse(SINCE).plusMillis(ELAPSED_MS), ZoneOffset.UTC)

    private fun TestScope.completion() = OnboardingCompletion(
        install,
        taskDao,
        analytics,
        attributionTracker,
        crashReporter,
        backgroundScope,
        clock,
    )

    @Test
    fun `완료 대기가 없으면 할 일을 관찰하지 않는다`() = runTest {
        completion().start()
        runCurrent()

        verify(exactly = 0) { taskDao.observeOwnTaskCreatedAfter(any()) }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `완료 대기가 켜진 뒤에만 그 시각 이후를 관찰한다`() = runTest {
        completion().start()
        runCurrent()
        verify(exactly = 0) { taskDao.observeOwnTaskCreatedAfter(any()) }

        pendingSince.value = SINCE
        runCurrent()

        verify(exactly = 1) { taskDao.observeOwnTaskCreatedAfter(SINCE) }
    }

    @Test
    fun `전송 기록을 이벤트보다 먼저 남기고 이벤트와 튜토리얼 완료는 1회씩이다`() = runTest {
        pendingSince.value = SINCE

        completion().start()
        runCurrent()

        coVerifyOrder {
            install.markOnboardingCompleted()
            analytics.logEvent(EVENT, any())
        }
        verify(exactly = 1) { analytics.logEvent(EVENT, mapOf(PARAM_ELAPSED_MS to ELAPSED_MS)) }
        verify(exactly = 1) { attributionTracker.trackTutorialCompleted() }
    }

    @Test
    fun `자기 할 일이 생기기 전에는 전송하지 않는다`() = runTest {
        val created = MutableStateFlow(false)
        every { taskDao.observeOwnTaskCreatedAfter(any()) } returns created
        pendingSince.value = SINCE

        completion().start()
        runCurrent()
        coVerify(exactly = 0) { install.markOnboardingCompleted() }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }

        created.value = true
        runCurrent()

        coVerify(exactly = 1) { install.markOnboardingCompleted() }
        verify(exactly = 1) { analytics.logEvent(EVENT, any()) }
    }

    @Test
    fun `전송 기록이 대기를 지워도 이벤트는 끝까지 나간다`() = runTest {
        coEvery { install.markOnboardingCompleted() } coAnswers { pendingSince.value = null }
        pendingSince.value = SINCE

        completion().start()
        runCurrent()

        verify(exactly = 1) { analytics.logEvent(EVENT, any()) }
        verify(exactly = 1) { attributionTracker.trackTutorialCompleted() }
    }

    @Test
    fun `start를 두 번 불러도 한 번만 관찰한다`() = runTest {
        pendingSince.value = SINCE
        val completion = completion()

        completion.start()
        completion.start()
        runCurrent()

        verify(exactly = 1) { taskDao.observeOwnTaskCreatedAfter(any()) }
        verify(exactly = 1) { analytics.logEvent(EVENT, any()) }
    }

    @Test
    fun `전송 기록이 실패하면 이벤트 없이 보고만 한다`() = runTest {
        val boom = IllegalStateException("datastore")
        coEvery { install.markOnboardingCompleted() } throws boom
        pendingSince.value = SINCE

        completion().start()
        runCurrent()

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
        verify(exactly = 0) { attributionTracker.trackTutorialCompleted() }
        verify(exactly = 1) { crashReporter.recordException(boom) }
    }

    private companion object {
        const val SINCE = "2026-09-30T10:00:00.000Z"
        const val ELAPSED_MS = 90_000L
        const val EVENT = "onboarding_completed"
        const val PARAM_ELAPSED_MS = "elapsed_ms"
    }
}
