package com.untangle.feature.settings.presentation.notification

import android.util.Log
import com.google.common.truth.Truth.assertThat
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationSettingsViewModelTest {

    private val settingsPreferences: SettingsPreferencesDataSource = mockk()

    private val reminderEnabled = MutableStateFlow(true)
    private val requestCount = MutableStateFlow(0)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { settingsPreferences.reminderEnabled } returns reminderEnabled
        every { settingsPreferences.notificationPermissionRequestCount } returns requestCount
        coEvery { settingsPreferences.setReminderEnabled(any()) } just Runs
        coEvery { settingsPreferences.incrementNotificationPermissionRequestCount() } just Runs
        mockkStatic(Log::class)
        every { Log.w(any<String>(), any<String>(), any<Throwable>()) } returns 0
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkStatic(Log::class)
    }

    private fun viewModel() = NotificationSettingsViewModel(settingsPreferences = settingsPreferences)

    /** 권한 없는 기기의 출발점 — 상태 기본값은 허용이라 시스템 값을 먼저 넣는다. */
    private fun viewModelWithoutPermission() = viewModel().apply {
        handleIntent(NotificationSettingsContract.Intent.PermissionRefreshed(granted = false))
    }

    @Test
    fun `요청 횟수가 남아 있으면 권한을 요청하고 횟수를 올린다`() = runTest {
        requestCount.value = 1
        val vm = viewModelWithoutPermission()
        val effects = collectSideEffects(vm)

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = true))

        assertThat(effects).containsExactly(NotificationSettingsContract.SideEffect.RequestPermission)
        coVerify(exactly = 1) { settingsPreferences.incrementNotificationPermissionRequestCount() }
        coVerify(exactly = 0) { settingsPreferences.setReminderEnabled(any()) }
    }

    @Test
    fun `요청 횟수를 소진하면 묻지 않고 시스템 알림 설정으로 보낸다`() = runTest {
        requestCount.value = 2
        val vm = viewModelWithoutPermission()
        val effects = collectSideEffects(vm)

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = true))

        assertThat(effects)
            .containsExactly(NotificationSettingsContract.SideEffect.OpenSystemNotificationSettings)
        coVerify(exactly = 0) { settingsPreferences.incrementNotificationPermissionRequestCount() }
        coVerify(exactly = 0) { settingsPreferences.setReminderEnabled(any()) }
    }

    @Test
    fun `권한을 거절하면 토글은 켜지지 않는다`() = runTest {
        val vm = viewModelWithoutPermission()

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = true))
        vm.handleIntent(NotificationSettingsContract.Intent.PermissionRequestResult(granted = false))

        coVerify(exactly = 0) { settingsPreferences.setReminderEnabled(any()) }
        // 저장된 토글은 기본값 그대로 켜짐이지만, 권한이 없으면 켜진 것으로 보이지 않는다.
        assertThat(vm.uiState.value.isReminderOn).isFalse()
    }

    @Test
    fun `권한을 허용하면 사용자가 요청한 켜기가 저장된다`() = runTest {
        val vm = viewModelWithoutPermission()

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = true))
        vm.handleIntent(NotificationSettingsContract.Intent.PermissionRequestResult(granted = true))

        coVerify(exactly = 1) { settingsPreferences.setReminderEnabled(true) }
        assertThat(vm.uiState.value.isReminderOn).isTrue()
    }

    @Test
    fun `토글을 끄면 권한과 무관하게 꺼짐이 저장된다`() = runTest {
        val vm = viewModel()

        vm.handleIntent(NotificationSettingsContract.Intent.SetReminder(enabled = false))

        coVerify(exactly = 1) { settingsPreferences.setReminderEnabled(false) }
        coVerify(exactly = 0) { settingsPreferences.incrementNotificationPermissionRequestCount() }
    }

    private fun TestScope.collectSideEffects(
        vm: NotificationSettingsViewModel,
    ): List<NotificationSettingsContract.SideEffect> {
        val effects = mutableListOf<NotificationSettingsContract.SideEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sideEffect.collect { effects += it }
        }
        return effects
    }
}
