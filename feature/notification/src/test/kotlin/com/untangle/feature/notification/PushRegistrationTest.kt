package com.untangle.feature.notification

import android.content.Context
import com.google.android.gms.tasks.Tasks
import com.google.common.truth.Truth.assertThat
import com.google.firebase.messaging.FirebaseMessaging
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notification.data.local.NotificationDataStore
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import com.untangle.feature.notification.data.remote.datasource.NotificationInstallationRemoteDataSource
import com.untangle.feature.notification.data.remote.datasource.NotificationAccountRemoteDataSource
import com.untangle.feature.notification.data.remote.dto.InstallationRequestDto
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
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
        val store = mockk<NotificationDataStore> {
            coEvery { tokenOwner() } returns null
            coEvery { profileOwner() } returns "acct-1"
        }
        val remote = mockk<NotificationInstallationRemoteDataSource>()
        val crashReporter = mockk<CrashReporter>(relaxed = true)

        PushRegistration(mockk<Context>(), tokenManager, store, remote, mockk(), answered(null), mockk(relaxed = true), crashReporter).start()

        verify(timeout = 5_000, exactly = 1) { crashReporter.recordException(any<IOException>()) }
        coVerify(exactly = 0) { remote.putInstallation(any(), any(), any()) }
        coVerify(exactly = 0) { store.setTokenOwner(any()) }
    }

    @Test
    fun `토큰 소유 계정이 바뀌면 server_push 알림 취소가 토큰 삭제보다 먼저다`() {
        mockkStatic(FirebaseMessaging::class)
        val messaging = mockk<FirebaseMessaging>()
        every { FirebaseMessaging.getInstance() } returns messaging
        every { messaging.deleteToken() } returns Tasks.forException(IOException("fcm"))
        val tokenManager = mockk<TokenManager> {
            every { authState } returns MutableStateFlow(AuthState.Authenticated)
            every { userId } returns MutableStateFlow("acct-2")
        }
        val store = mockk<NotificationDataStore> { coEvery { tokenOwner() } returns "acct-1" }
        val remote = mockk<NotificationInstallationRemoteDataSource>()
        val pushNotifier = mockk<PushNotifier> { coEvery { cancelAll() } returns Unit }
        val crashReporter = mockk<CrashReporter>(relaxed = true)

        PushRegistration(mockk<Context>(), tokenManager, store, remote, mockk(), answered(null), pushNotifier, crashReporter).start()

        verify(timeout = 5_000, exactly = 1) { crashReporter.recordException(any<IOException>()) }
        coVerifyOrder {
            pushNotifier.cancelAll()
            messaging.deleteToken()
        }
        coVerify(exactly = 0) { remote.putInstallation(any(), any(), any()) }
    }

    @Test
    fun `동의 답이 없으면 notificationsEnabled 를 false 로 보낸다`() {
        assertThat(sentBody(consent = null).notificationsEnabled).isFalse()
    }

    @Test
    fun `동의했으면 notificationsEnabled 를 true 로 보낸다`() {
        assertThat(sentBody(consent = true).notificationsEnabled).isTrue()
    }

    @Test
    fun `시간대와 언어를 올리지 않은 계정이면 올리고 소유 계정으로 적는다`() {
        val owned = CompletableDeferred<Unit>()
        val store = stoppedStore(profileOwner = null)
        coEvery { store.setProfileOwner("acct-1") } coAnswers { owned.complete(Unit) }
        val accountRemote = mockk<NotificationAccountRemoteDataSource>(relaxed = true)

        registration(store, accountRemote).start()

        runBlocking { withTimeout(5_000) { owned.await() } }
        coVerifyOrder {
            accountRemote.putTimeZone("acct-1", any())
            accountRemote.putLocale("acct-1", any())
            store.setProfileOwner("acct-1")
        }
    }

    @Test
    fun `이미 올린 계정이면 시간대와 언어를 다시 보내지 않는다`() {
        val read = CompletableDeferred<Unit>()
        val store = stoppedStore(profileOwner = null)
        coEvery { store.profileOwner() } coAnswers { read.complete(Unit); "acct-1" }
        val accountRemote = mockk<NotificationAccountRemoteDataSource>(relaxed = true)

        registration(store, accountRemote).start()

        runBlocking { withTimeout(5_000) { read.await() } }
        coVerify(exactly = 0) { accountRemote.putTimeZone(any(), any()) }
    }

    private fun sentBody(consent: Boolean?): InstallationRequestDto {
        mockkStatic(FirebaseMessaging::class)
        val messaging = mockk<FirebaseMessaging>()
        every { FirebaseMessaging.getInstance() } returns messaging
        every { messaging.token } returns Tasks.forResult("fcm-token")
        val store = mockk<NotificationDataStore> {
            coEvery { tokenOwner() } returns null
            coEvery { profileOwner() } returns "acct-1"
            coEvery { setTokenOwner(any()) } returns Unit
            coEvery { installationId() } returns "inst-1"
        }
        val body = CompletableDeferred<InstallationRequestDto>()
        val remote = mockk<NotificationInstallationRemoteDataSource> {
            coEvery { putInstallation("inst-1", "acct-1", any()) } coAnswers { body.complete(thirdArg()); mockk() }
        }
        PushRegistration(
            RuntimeEnvironment.getApplication(), signedIn(), store, remote, mockk(), answered(consent),
            mockk(relaxed = true), mockk(relaxed = true),
        ).start()
        return runBlocking { withTimeout(5_000) { body.await() } }
    }

    /** 설치 등록 쪽은 토큰 조회 실패로 멈춰 두고 시간대·언어 전송만 본다. */
    private fun registration(store: NotificationDataStore, accountRemote: NotificationAccountRemoteDataSource): PushRegistration {
        mockkStatic(FirebaseMessaging::class)
        val messaging = mockk<FirebaseMessaging>()
        every { FirebaseMessaging.getInstance() } returns messaging
        every { messaging.token } returns Tasks.forException(IOException("fcm"))
        return PushRegistration(
            RuntimeEnvironment.getApplication(), signedIn(), store, mockk(), accountRemote, answered(null),
            mockk(relaxed = true), mockk(relaxed = true),
        )
    }

    private fun stoppedStore(profileOwner: String?): NotificationDataStore = mockk {
        coEvery { tokenOwner() } returns null
        coEvery { profileOwner() } returns profileOwner
    }

    private fun signedIn(): TokenManager = mockk {
        every { authState } returns MutableStateFlow(AuthState.Authenticated)
        every { userId } returns MutableStateFlow("acct-1")
    }

    private fun answered(consent: Boolean?): SettingsPreferencesDataSource = mockk {
        every { pushEnabled } returns MutableStateFlow(consent)
    }
}
