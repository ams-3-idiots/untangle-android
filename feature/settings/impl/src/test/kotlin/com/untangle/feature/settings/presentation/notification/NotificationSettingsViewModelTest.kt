package com.untangle.feature.settings.presentation.notification

import android.util.Log
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationSettingsViewModelTest {

    private val settingsPreferences: SettingsPreferencesDataSource = mockk()
    private val analytics: AnalyticsHelper = mockk(relaxed = true)

    private val reminderEnabled = MutableStateFlow(true)
    private val marketingConsent = MutableStateFlow<Boolean?>(null)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { settingsPreferences.reminderEnabled } returns reminderEnabled
        coEvery { settingsPreferences.setReminderEnabled(any()) } coAnswers {
            reminderEnabled.value = firstArg()
        }
        every { settingsPreferences.marketingConsent } returns marketingConsent
        coEvery { settingsPreferences.setMarketingConsent(any()) } coAnswers {
            marketingConsent.value = firstArg()
        }
        mockkStatic(Log::class)
        every { Log.w(any<String>(), any<String>(), any<Throwable>()) } returns 0
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkStatic(Log::class)
    }

    private fun viewModel() = NotificationSettingsViewModel(
        settingsPreferences = settingsPreferences,
        analytics = analytics,
    )

    /** 권한 없는 기기의 출발점 — 상태 기본값은 허용이라 시스템 값을 먼저 넣는다. */
    private fun viewModelWithoutPermission() = viewModel().apply {
        handleIntent(
            NotificationSettingsContract.Intent.PermissionRefreshed(
                granted = false,
                isRuntimePermissionRequired = true,
            ),
        )
    }

    @Test
    fun `권한 없이 켜면 저장하지 않고 권한 안내 다이얼로그를 띄운다`() = runTest {
        val vm = viewModelWithoutPermission()

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = true))

        assertThat(vm.uiState.value.isPermissionDialogVisible).isTrue()
        coVerify(exactly = 0) { settingsPreferences.setReminderEnabled(any()) }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }

        vm.handleIntent(NotificationSettingsContract.Intent.DismissPermissionDialog)
        assertThat(vm.uiState.value.isPermissionDialogVisible).isFalse()
    }

    @Test
    fun `권한 없이 광고성 동의를 켜면 저장하지 않고 권한 안내 다이얼로그를 띄운다`() = runTest {
        val vm = viewModelWithoutPermission()

        vm.handleIntent(NotificationSettingsContract.Intent.SetMarketingConsent(consented = true))

        assertThat(vm.uiState.value.isPermissionDialogVisible).isTrue()
        coVerify(exactly = 0) { settingsPreferences.setMarketingConsent(any()) }
    }

    @Test
    fun `광고성 동의는 묻기 전 꺼짐으로 보이고 권한이 있으면 켜고 끈 값을 저장한다`() = runTest {
        val vm = viewModel()
        assertThat(vm.uiState.value.isMarketingOn).isFalse()

        vm.handleIntent(NotificationSettingsContract.Intent.SetMarketingConsent(consented = true))
        assertThat(vm.uiState.value.isMarketingOn).isTrue()

        vm.handleIntent(NotificationSettingsContract.Intent.SetMarketingConsent(consented = false))
        assertThat(vm.uiState.value.isMarketingOn).isFalse()
        coVerify(exactly = 1) { settingsPreferences.setMarketingConsent(false) }
    }

    @Test
    fun `동의했어도 권한이 없으면 광고성 토글은 꺼져 보인다`() = runTest {
        marketingConsent.value = true
        val vm = viewModelWithoutPermission()

        assertThat(vm.uiState.value.isMarketingOn).isFalse()
    }

    @Test
    fun `토글을 끄면 권한과 무관하게 꺼짐이 저장된다`() = runTest {
        val vm = viewModel()

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = false))

        coVerify(exactly = 1) { settingsPreferences.setReminderEnabled(false) }
        verify(exactly = 1) {
            analytics.logEvent("notification_toggle_changed", mapOf("enabled" to false))
        }
    }

    @Test
    fun `초기 저장 값과 이후 외부 변경을 읽는 것은 사용자 토글이 아니다`() = runTest {
        reminderEnabled.value = false
        val vm = viewModel()
        assertThat(vm.uiState.value.isReminderOn).isFalse()

        reminderEnabled.value = true

        assertThat(vm.uiState.value.isReminderOn).isTrue()
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
        coVerify(exactly = 0) { settingsPreferences.setReminderEnabled(any()) }
    }

    @Test
    fun `시스템 설정 복귀는 속성만 갱신하고 권한 콜백이나 토글로 집계하지 않는다`() = runTest {
        val vm = viewModelWithoutPermission()

        vm.handleIntent(
            NotificationSettingsContract.Intent.PermissionRefreshed(
                granted = true,
                isRuntimePermissionRequired = true,
            ),
        )

        assertThat(vm.uiState.value.isReminderOn).isTrue()
        verify(exactly = 1) { analytics.setUserProperty("notif_permission", "granted") }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
        coVerify(exactly = 0) { settingsPreferences.setReminderEnabled(any()) }
    }

    @Test
    fun `런타임 권한이 없는 OS는 허용으로 표시하되 속성은 n_a다`() = runTest {
        val vm = viewModel()

        vm.handleIntent(
            NotificationSettingsContract.Intent.PermissionRefreshed(
                granted = true,
                isRuntimePermissionRequired = false,
            ),
        )

        assertThat(vm.uiState.value.isReminderOn).isTrue()
        verify(exactly = 1) { analytics.setUserProperty("notif_permission", "n_a") }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `저장된 토글과 같은 값의 요청은 변경 이벤트를 남기지 않는다`() = runTest {
        reminderEnabled.value = false
        val vm = viewModel()

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = false))

        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `토글 저장을 기다리는 동안 이벤트가 없고 성공한 뒤 기록한다`() = runTest {
        val saved = CompletableDeferred<Unit>()
        coEvery { settingsPreferences.setReminderEnabled(false) } coAnswers {
            saved.await()
            reminderEnabled.value = false
        }
        val vm = viewModel()

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = false))
        verify(exactly = 0) { analytics.logEvent(any(), any()) }

        saved.complete(Unit)

        assertThat(vm.uiState.value.isReminderOn).isFalse()
        verify(exactly = 1) {
            analytics.logEvent("notification_toggle_changed", mapOf("enabled" to false))
        }
    }

    @Test
    fun `토글 저장 실패는 성공 이벤트를 남기지 않는다`() = runTest {
        coEvery { settingsPreferences.setReminderEnabled(false) } throws IOException("write failed")
        val vm = viewModel()

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = false))

        assertThat(vm.uiState.value.isReminderOn).isTrue()
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun `저장 완료 전에 같은 요청이 겹쳐도 실제 전이는 한 번만 기록한다`() = runTest {
        val saved = CompletableDeferred<Unit>()
        coEvery { settingsPreferences.setReminderEnabled(false) } coAnswers {
            saved.await()
            reminderEnabled.value = false
        }
        val vm = viewModel()

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = false))
        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = false))
        verify(exactly = 0) { analytics.logEvent(any(), any()) }

        saved.complete(Unit)

        verify(exactly = 1) {
            analytics.logEvent("notification_toggle_changed", mapOf("enabled" to false))
        }
    }
}
