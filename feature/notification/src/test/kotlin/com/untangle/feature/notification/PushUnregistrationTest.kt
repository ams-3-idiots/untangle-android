package com.untangle.feature.notification

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.feature.notification.data.local.NotificationDataStore
import com.untangle.feature.notification.data.remote.datasource.NotificationInstallationRemoteDataSource
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class PushUnregistrationTest {

    private val store = mockk<NotificationDataStore>()
    private val remote = mockk<NotificationInstallationRemoteDataSource>()
    private val crashReporter = mockk<CrashReporter>(relaxed = true)
    private val unregistration = PushUnregistration(store, remote, crashReporter)

    @Test
    fun `저장된 설치 id 가 있으면 그 id 와 계정으로 DELETE 한다`() = runTest {
        coEvery { store.currentId() } returns "inst-1"
        coEvery { remote.deleteInstallation(any(), any()) } just Runs

        unregistration.prepare("acct-1")

        coVerify(exactly = 1) { remote.deleteInstallation("inst-1", "acct-1") }
    }

    @Test
    fun `저장된 설치 id 가 없으면 서버를 부르지 않는다`() = runTest {
        coEvery { store.currentId() } returns null

        unregistration.prepare("acct-1")

        coVerify(exactly = 0) { remote.deleteInstallation(any(), any()) }
    }

    @Test
    fun `DELETE 실패는 기록만 하고 던지지 않는다`() = runTest {
        coEvery { store.currentId() } returns "inst-1"
        coEvery { remote.deleteInstallation(any(), any()) } throws IOException("offline")

        unregistration.prepare("acct-1")

        verify(exactly = 1) { crashReporter.recordException(any<IOException>()) }
    }
}
