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
import com.untangle.feature.notification.data.remote.datasource.NotificationPreferenceRemoteDataSource
import com.untangle.feature.notification.data.remote.dto.PreferenceResponseDto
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
        val store = mockk<NotificationDataStore> { coEvery { tokenOwner() } returns null }
        val remote = mockk<NotificationInstallationRemoteDataSource>()
        val crashReporter = mockk<CrashReporter>(relaxed = true)

        PushRegistration(mockk<Context>(), tokenManager, store, remote, mockk(), unanswered(), mockk(relaxed = true), crashReporter).start()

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

        PushRegistration(mockk<Context>(), tokenManager, store, remote, mockk(), unanswered(), pushNotifier, crashReporter).start()

        verify(timeout = 5_000, exactly = 1) { crashReporter.recordException(any<IOException>()) }
        coVerifyOrder {
            pushNotifier.cancelAll()
            messaging.deleteToken()
        }
        coVerify(exactly = 0) { remote.putInstallation(any(), any(), any()) }
    }

    @Test
    fun `설치 등록 본문의 capabilities 에 personal_notice_v1 을 싣는다`() {
        mockkStatic(FirebaseMessaging::class)
        val messaging = mockk<FirebaseMessaging>()
        every { FirebaseMessaging.getInstance() } returns messaging
        every { messaging.token } returns Tasks.forResult("fcm-token")
        val tokenManager = mockk<TokenManager> {
            every { authState } returns MutableStateFlow(AuthState.Authenticated)
            every { userId } returns MutableStateFlow("acct-1")
        }
        val store = mockk<NotificationDataStore> {
            coEvery { tokenOwner() } returns null
            coEvery { setTokenOwner(any()) } returns Unit
            coEvery { installationId() } returns "inst-1"
        }
        val body = CompletableDeferred<InstallationRequestDto>()
        val remote = mockk<NotificationInstallationRemoteDataSource> {
            coEvery { putInstallation("inst-1", "acct-1", any()) } coAnswers { body.complete(thirdArg()); mockk() }
        }

        PushRegistration(RuntimeEnvironment.getApplication(), tokenManager, store, remote, mockk(), unanswered(), mockk(relaxed = true), mockk(relaxed = true)).start()

        val sent = runBlocking { withTimeout(5_000) { body.await() } }
        assertThat(sent.capabilities).containsExactly("personal_notice_v1")
    }

    @Test
    fun `광고성 동의 답이 서버 값과 다르면 받은 revision으로 reengagement를 맞춘다`() {
        val patched = CompletableDeferred<Unit>()
        val preferenceRemote = mockk<NotificationPreferenceRemoteDataSource> {
            coEvery { getPreference("acct-1") } returns PreferenceResponseDto(reengagementEnabled = true, revision = 7)
            coEvery { patchPreference("acct-1", 7, false) } coAnswers { patched.complete(Unit); mockk() }
        }

        registration(preferenceRemote, consent = false).start()

        runBlocking { withTimeout(5_000) { patched.await() } }
    }

    @Test
    fun `서버 값이 답과 같으면 PATCH하지 않는다`() {
        val read = CompletableDeferred<Unit>()
        val preferenceRemote = mockk<NotificationPreferenceRemoteDataSource> {
            coEvery { getPreference("acct-1") } coAnswers {
                read.complete(Unit)
                PreferenceResponseDto(reengagementEnabled = true, revision = 7)
            }
        }

        registration(preferenceRemote, consent = true).start()

        runBlocking { withTimeout(5_000) { read.await() } }
        coVerify(exactly = 0) { preferenceRemote.patchPreference(any(), any(), any()) }
    }

    /** 설치 등록 쪽은 토큰 조회 실패로 멈춰 두고 동의 동조만 본다. */
    private fun registration(preferenceRemote: NotificationPreferenceRemoteDataSource, consent: Boolean?): PushRegistration {
        mockkStatic(FirebaseMessaging::class)
        val messaging = mockk<FirebaseMessaging>()
        every { FirebaseMessaging.getInstance() } returns messaging
        every { messaging.token } returns Tasks.forException(IOException("fcm"))
        val tokenManager = mockk<TokenManager> {
            every { authState } returns MutableStateFlow(AuthState.Authenticated)
            every { userId } returns MutableStateFlow("acct-1")
        }
        val store = mockk<NotificationDataStore> { coEvery { tokenOwner() } returns null }
        val settings = mockk<SettingsPreferencesDataSource> { every { marketingConsent } returns MutableStateFlow(consent) }
        return PushRegistration(
            mockk<Context>(), tokenManager, store, mockk(), preferenceRemote, settings, mockk(relaxed = true), mockk(relaxed = true),
        )
    }

    /** 묻기 전(null)이라 동의 동조가 서버를 부르지 않는다. */
    private fun unanswered(): SettingsPreferencesDataSource = mockk {
        every { marketingConsent } returns MutableStateFlow(null)
    }
}
