package com.untangle.feature.notification

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.auth.TokenManager
import com.untangle.core.database.dao.EngagementDao
import com.untangle.core.database.model.EngagementEventEntity
import com.untangle.feature.notification.data.local.NotificationDataStore
import com.untangle.feature.notification.data.remote.datasource.EngagementEventRemoteDataSource
import com.untangle.feature.notification.data.remote.dto.EngagementBatchResponseDto
import com.untangle.feature.notification.data.remote.dto.EngagementRejectedDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class EngagementReporterTest {

    private val engagementDao = mockk<EngagementDao>(relaxed = true)
    private val tokenManager = mockk<TokenManager> { every { userId } returns MutableStateFlow("acct-1") }
    private val store = mockk<NotificationDataStore> {
        coEvery { currentId() } returns "inst-1"
        coEvery { tokenOwner() } returns "acct-1"
    }
    private val remote = mockk<EngagementEventRemoteDataSource>()
    private val crashReporter = mockk<CrashReporter>(relaxed = true)

    @Test
    fun `수락된 이벤트만 지우고 거절된 이벤트는 표시하고 기록한다`() = runTest {
        coEvery { engagementDao.getPending(any()) } returnsMany listOf(listOf(event("e1", 1), event("e2", 2)), emptyList())
        coEvery { remote.postBatch("acct-1", any()) } returns EngagementBatchResponseDto(
            acceptedEventIds = listOf("e1"),
            rejected = listOf(EngagementRejectedDto("e2", "sequence_conflict")),
        )

        reporter().flush()

        coVerify(ordering = io.mockk.Ordering.ORDERED) {
            engagementDao.adoptInstallation("inst-1")
            engagementDao.delete(listOf("e1"))
            engagementDao.markRejected("e2", "sequence_conflict")
        }
        coVerify(exactly = 0) { engagementDao.delete(match { "e2" in it }) }
        verify { crashReporter.recordException(any()) }
    }

    @Test
    fun `설치가 앞 계정 소유면 보내지도 채택하지도 않는다`() = runTest {
        coEvery { store.tokenOwner() } returns "acct-0"

        reporter().flush()

        coVerify(exactly = 0) { engagementDao.adoptInstallation(any()) }
        coVerify(exactly = 0) { remote.postBatch(any(), any()) }
    }

    private fun reporter() = EngagementReporter(
        engagementDao = engagementDao,
        taskDao = mockk(),
        syncStatus = mockk(),
        taskReminders = mockk(),
        pushRegistration = mockk(),
        tokenManager = tokenManager,
        store = store,
        remote = remote,
        scope = mockk(),
        crashReporter = crashReporter,
    )

    private fun event(id: String, sequence: Long) = EngagementEventEntity(
        eventId = id,
        installationId = "inst-1",
        sequence = sequence,
        type = "app_foregrounded",
        occurredAt = "2026-11-01T01:05:00.000Z",
        properties = """{"sessionId":"s1"}""",
        rejectedReason = null,
    )
}
