package com.untangle.feature.notification

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.auth.TokenManager
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import com.untangle.feature.notification.data.remote.datasource.FirebaseTokenRemoteDataSource
import io.mockk.coEvery
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class FirebaseTokenRegistrarTest {

    private data class Sent(val token: String, val enabled: Boolean, val timezone: String)

    private val userId = MutableStateFlow<String?>(null)
    private val enabled = MutableStateFlow(true)
    private val tokenManager: TokenManager = mockk { every { userId } returns this@FirebaseTokenRegistrarTest.userId }
    private val settings: SettingsPreferencesDataSource = mockk { every { reminderEnabled } returns enabled }
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val sent = mutableListOf<Sent>()
    private var failNext: Throwable? = null
    private var putDelayMillis = 0L
    private val remote: FirebaseTokenRemoteDataSource = mockk {
        coEvery { putFirebaseToken(any(), any(), any()) } coAnswers {
            delay(putDelayMillis)
            failNext?.let { failNext = null; throw it }
            sent += Sent(firstArg(), secondArg(), thirdArg())
        }
    }

    @Test
    fun `사용자 id가 없으면 새 토큰을 받아도 보내지 않는다`() = runTest {
        val registrar = start()

        registrar.onNewToken()
        runCurrent()

        assertThat(sent).isEmpty()
    }

    @Test
    fun `사용자 id가 생기면 토큰과 허용 값과 시간대를 보낸다`() = runTest {
        start()

        userId.value = "u1"
        runCurrent()

        assertThat(sent).containsExactly(Sent("fcm-token", true, TimeZone.getDefault().id))
    }

    @Test
    fun `허용 값이 바뀌면 같은 토큰으로 다시 보낸다`() = runTest {
        start()
        userId.value = "u1"
        runCurrent()

        enabled.value = false
        runCurrent()

        assertThat(sent.map { it.enabled }).containsExactly(true, false).inOrder()
        assertThat(sent.map { it.token }.toSet()).containsExactly("fcm-token")
    }

    @Test
    fun `앞 전송이 끝나기 전에 허용 값이 바뀌어도 앞 전송을 취소하지 않고 차례로 보낸다`() = runTest {
        putDelayMillis = 1_000
        start()
        userId.value = "u1"
        runCurrent()

        enabled.value = false
        advanceTimeBy(2_100)
        runCurrent()

        assertThat(sent.map { it.enabled }).containsExactly(true, false).inOrder()
    }

    @Test
    fun `새 토큰을 받으면 다시 보낸다`() = runTest {
        val registrar = start()
        userId.value = "u1"
        runCurrent()

        registrar.onNewToken()
        runCurrent()

        assertThat(sent).hasSize(2)
    }

    @Test
    fun `전송이 실패해도 예외는 밖으로 나가지 않고 기록되며 다음 변경은 다시 보낸다`() = runTest {
        val failure = IOException("offline")
        failNext = failure
        start()

        userId.value = "u1"
        runCurrent()
        enabled.value = false
        runCurrent()

        verify { crashReporter.recordException(failure) }
        assertThat(sent).containsExactly(Sent("fcm-token", false, TimeZone.getDefault().id))
    }

    private fun TestScope.start(): FirebaseTokenRegistrar =
        FirebaseTokenRegistrar(tokenManager, settings, remote, crashReporter, backgroundScope) { "fcm-token" }
            .also { it.start(); runCurrent() }
}
