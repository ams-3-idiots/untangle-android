package com.untangle.app

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.untangle.app.attribution.InstallAttribution
import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import com.untangle.core.datastore.user.UserPreferencesDataSource
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationPermissionAnalyticsTest {
    private val analytics = mockk<AnalyticsHelper>(relaxed = true)
    private val store = ViewModelStore()
    private lateinit var viewModel: MainActivityViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        val tokenManager = mockk<TokenManager>(relaxed = true)
        every { tokenManager.authState } returns MutableStateFlow(AuthState.Loading)
        every { tokenManager.userId } returns MutableStateFlow(null)
        val userPreferences = mockk<UserPreferencesDataSource>()
        every { userPreferences.onboardingChatDone } returns flowOf(false)
        val settingsPreferences = mockk<SettingsPreferencesDataSource>()
        every { settingsPreferences.notificationPermissionRequestCount } returns flowOf(0)
        viewModel = MainActivityViewModel(
            SavedStateHandle(), tokenManager, userPreferences, settingsPreferences,
            analytics, mockk(relaxed = true), mockk<AttributionTracker>(relaxed = true),
            mockk<InstallAttribution>(relaxed = true),
        )
        store.put("root", viewModel)
    }

    @After
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun systemRefresh_updatesPropertyWithoutInventingAPermissionRequest() {
        viewModel.updateNotificationPermission(false)
        viewModel.updateNotificationPermission(true)
        viewModel.updateNotificationPermission(null)

        verify { analytics.setUserProperty("notif_permission", "denied") }
        verify { analytics.setUserProperty("notif_permission", "granted") }
        verify { analytics.setUserProperty("notif_permission", "n_a") }
        verify(exactly = 0) { analytics.logEvent(any(), any()) }
    }

    @Test
    fun actualPermissionResults_recordEachDecisionWithStartupSource() {
        viewModel.onNotificationPermissionResult(false)
        viewModel.onNotificationPermissionResult(true)

        verify(exactly = 1) {
            analytics.logEvent(
                "notification_permission_result",
                mapOf("granted" to false, "source" to "startup"),
            )
        }
        verify(exactly = 1) {
            analytics.logEvent(
                "notification_permission_result",
                mapOf("granted" to true, "source" to "startup"),
            )
        }
        verify { analytics.setUserProperty("notif_permission", "granted") }
    }
}
