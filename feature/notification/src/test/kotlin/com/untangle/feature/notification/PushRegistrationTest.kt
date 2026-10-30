package com.untangle.feature.notification

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notification.data.local.NotificationDataStore
import com.untangle.feature.notification.data.remote.datasource.NotificationInstallationRemoteDataSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Test
import java.io.IOException

class PushRegistrationTest {

    @After
    fun tearDown() = unmockkAll()

    @Test
    fun `토큰 조회가 실패하면 기록만 하고 등록하지 않는다`() {
        mockkStatic(FirebaseMessaging::class)
        val messaging = mockk<FirebaseMessaging>()
        every { FirebaseMessaging.getInstance() } returns messaging
        every { messaging.token } returns Tasks.forException(IOException("fcm"))
        val tokenManager = mockk<TokenManager> {
            every { authState } returns MutableStateFlow(AuthState.Authenticated)
            every { userId } returns MutableStateFlow("acct-1")
        }
        val store = mockk<NotificationDataStore> { coEvery { tokenOwner() } returns null }
        val remote = mockk<NotificationInstallationRemoteDataSource>()
        val crashReporter = mockk<CrashReporter>(relaxed = true)

        PushRegistration(mockk<Context>(), tokenManager, store, remote, crashReporter).start()

        verify(timeout = 5_000, exactly = 1) { crashReporter.recordException(any<IOException>()) }
        coVerify(exactly = 0) { remote.putInstallation(any(), any(), any()) }
        coVerify(exactly = 0) { store.setTokenOwner(any()) }
    }
}
