package com.untangle.app

import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.SettingsRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import org.junit.Test

class SessionLossNavigationTest {

    @Test
    fun `미인증인 제품 백스택은 로그인으로 교체한다`() {
        assertThat(
            sessionEntryAction(
                authState = AuthState.Unauthenticated,
                productBackStackReady = true,
                pendingDeepLink = null,
            ),
        ).isEqualTo(SessionEntryAction.NavigateToLogin)
    }

    @Test
    fun `미인증 제품 백스택에서는 보류한 진입보다 로그인을 우선한다`() {
        assertThat(
            sessionEntryAction(
                authState = AuthState.Unauthenticated,
                productBackStackReady = true,
                pendingDeepLink = "untangle://plan",
            ),
        ).isEqualTo(SessionEntryAction.NavigateToLogin)
    }

    @Test
    fun `스플래시와 로그인에서는 미인증이어도 개입하지 않는다`() {
        assertThat(canOpenPendingDeepLink(listOf(SplashRoute))).isFalse()
        assertThat(canOpenPendingDeepLink(listOf(LoginRoute))).isFalse()
        assertThat(canOpenPendingDeepLink(listOf(TodoRoute, SplashRoute))).isFalse()
    }

    @Test
    fun `인증 제품 백스택에서는 보류한 진입을 연다`() {
        assertThat(
            sessionEntryAction(
                authState = AuthState.Authenticated,
                productBackStackReady = true,
                pendingDeepLink = "untangle://plan",
            ),
        ).isEqualTo(SessionEntryAction.OpenPendingDeepLink("untangle://plan"))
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
    fun `제품 백스택 판정은 제품 루트를 포함하고 인증 화면을 포함하지 않는다`() {
        assertThat(canOpenPendingDeepLink(listOf(TodoRoute))).isTrue()
        assertThat(canOpenPendingDeepLink(listOf(TodoRoute, PlanRoute()))).isTrue()
        assertThat(canOpenPendingDeepLink(listOf(TodoRoute, SettingsRoute))).isTrue()
        assertThat(canOpenPendingDeepLink(listOf(TodoRoute, LoginRoute))).isFalse()
    }

    @Test
    fun `실행 시점의 최신 인증 상태와 보류 진입을 함께 읽는다`() {
        var authState: AuthState = AuthState.Authenticated
        var pendingDeepLink: String? = "untangle://todo"
        val currentAuthState = { authState }
        val currentPendingDeepLink = { pendingDeepLink }

        authState = AuthState.Unauthenticated
        pendingDeepLink = "untangle://plan"
        assertThat(
            currentSessionEntryAction(
                currentAuthState = currentAuthState,
                currentPendingDeepLink = currentPendingDeepLink,
                currentProductBackStackReady = { true },
            ),
        ).isEqualTo(SessionEntryAction.NavigateToLogin)

        authState = AuthState.Authenticated
        assertThat(
            currentSessionEntryAction(
                currentAuthState = currentAuthState,
                currentPendingDeepLink = currentPendingDeepLink,
                currentProductBackStackReady = { true },
            ),
        ).isEqualTo(SessionEntryAction.OpenPendingDeepLink("untangle://plan"))
    }
}
