package com.untangle.app

import android.content.ComponentName
import android.content.Intent
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.SettingsRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionLossRestartTest {

    @Test
    fun `미인증인 제품 백스택만 다시 시작한다`() {
        assertThat(shouldRestartApplication(AuthState.Unauthenticated, listOf(TodoRoute))).isTrue()
        assertThat(
            shouldRestartApplication(
                AuthState.Unauthenticated,
                listOf(TodoRoute, PlanRoute()),
            ),
        ).isTrue()
        assertThat(
            shouldRestartApplication(
                AuthState.Unauthenticated,
                listOf(TodoRoute, SettingsRoute),
            ),
        ).isTrue()
    }

    @Test
    fun `스플래시와 로그인에서는 미인증이어도 다시 시작하지 않는다`() {
        assertThat(
            shouldRestartApplication(AuthState.Unauthenticated, listOf(SplashRoute)),
        ).isFalse()
        assertThat(
            shouldRestartApplication(AuthState.Unauthenticated, listOf(LoginRoute)),
        ).isFalse()
        assertThat(
            shouldRestartApplication(
                AuthState.Unauthenticated,
                listOf(TodoRoute, SplashRoute),
            ),
        ).isFalse()
    }

    @Test
    fun `인증 또는 로딩 중에는 제품 백스택이어도 다시 시작하지 않는다`() {
        assertThat(shouldRestartApplication(AuthState.Authenticated, listOf(TodoRoute))).isFalse()
        assertThat(shouldRestartApplication(AuthState.Loading, listOf(TodoRoute))).isFalse()
    }

    @Test
    fun `미인증 제품 백스택에서는 보류한 진입보다 재시작을 우선한다`() {
        assertThat(
            sessionEntryAction(
                authState = AuthState.Unauthenticated,
                productBackStackReady = true,
                pendingDeepLink = "untangle://plan",
            ),
        ).isEqualTo(SessionEntryAction.RestartApplication)
    }

    @Test
    fun `인증 제품 백스택에서는 보류한 진입을 연다`() {
        assertThat(
            sessionEntryAction(
                authState = AuthState.Authenticated,
                productBackStackReady = true,
                pendingDeepLink = "untangle://plan",
            ),
        ).isEqualTo(SessionEntryAction.OpenPendingDeepLink)
    }

    @Test
    fun `제품 백스택이 아니거나 보류한 진입이 없으면 할 일이 없다`() {
        assertThat(
            sessionEntryAction(
                authState = AuthState.Unauthenticated,
                productBackStackReady = false,
                pendingDeepLink = "untangle://plan",
            ),
        ).isEqualTo(SessionEntryAction.None)
        assertThat(
            sessionEntryAction(
                authState = AuthState.Authenticated,
                productBackStackReady = true,
                pendingDeepLink = null,
            ),
        ).isEqualTo(SessionEntryAction.None)
    }

    @Test
    fun `실행 직전 최신 세션과 진입으로 한 번만 재시작한다`() {
        var currentAuthState: AuthState = AuthState.Authenticated
        var currentPendingDeepLink: String? = "untangle://todo"
        val restartApplication = mockk<(String?) -> Unit>(relaxed = true)
        val openPendingDeepLink = mockk<(String) -> Unit>(relaxed = true)
        val authState = { currentAuthState }
        val pendingDeepLink = { currentPendingDeepLink }

        currentAuthState = AuthState.Unauthenticated
        currentPendingDeepLink = "untangle://plan"
        executeCurrentSessionEntryAction(
            currentAuthState = authState,
            currentPendingDeepLink = pendingDeepLink,
            currentProductBackStackReady = { true },
            onRestartApplication = restartApplication,
            onOpenPendingDeepLink = openPendingDeepLink,
        )

        verify(exactly = 1) { restartApplication("untangle://plan") }
        verify(exactly = 0) { openPendingDeepLink(any()) }
    }

    @Test
    fun `restartApplication은 보류한 진입을 실어 MainActivity 태스크를 새로 시작한다`() {
        val application = RuntimeEnvironment.getApplication()
        val pendingDeepLink = "untangle://plan/tasks/task-1?source=reminder"

        restartApplication(application, pendingDeepLink)

        val intent = shadowOf(application).nextStartedActivity
        assertThat(intent.component).isEqualTo(ComponentName(application, MainActivity::class.java))
        assertThat(intent.action).isEqualTo(Intent.ACTION_MAIN)
        assertThat(intent.categories).containsExactly(Intent.CATEGORY_LAUNCHER)
        assertThat(intent.flags).isEqualTo(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK,
        )
        assertThat(intent.data.toString()).isEqualTo(pendingDeepLink)
        assertThat(intent.extras).isNull()
    }

    @Test
    fun `보류한 진입이 없으면 재시작 Intent에도 data가 없다`() {
        val application = RuntimeEnvironment.getApplication()

        restartApplication(application, pendingDeepLink = null)

        assertThat(shadowOf(application).nextStartedActivity.data).isNull()
    }
}
