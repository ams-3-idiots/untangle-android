package com.untangle.app

import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.SettingsRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import org.junit.Test

class SessionLossNavigationTest {

    @Test
    fun `세션이 사라진 제품 백스택은 로그인으로 교체한다`() {
        assertThat(
            shouldNavigateToLogin(
                isSessionMissing = true,
                backStack = listOf(TodoRoute),
            ),
        ).isTrue()
    }

    @Test
    fun `세션이 있어도 제품 백스택은 로그인으로 교체하지 않는다`() {
        assertThat(
            shouldNavigateToLogin(
                isSessionMissing = false,
                backStack = listOf(TodoRoute),
            ),
        ).isFalse()
    }

    @Test
    fun `스플래시와 로그인에서는 세션이 없어도 개입하지 않는다`() {
        assertThat(
            shouldNavigateToLogin(
                isSessionMissing = true,
                backStack = listOf(SplashRoute),
            ),
        ).isFalse()
        assertThat(
            shouldNavigateToLogin(
                isSessionMissing = true,
                backStack = listOf(LoginRoute),
            ),
        ).isFalse()
        assertThat(
            shouldNavigateToLogin(
                isSessionMissing = true,
                backStack = listOf(TodoRoute, SplashRoute),
            ),
        ).isFalse()
    }

    @Test
    fun `제품 백스택 판정은 제품 루트를 포함하고 인증 화면을 포함하지 않는다`() {
        assertThat(canOpenPendingDeepLink(listOf(TodoRoute))).isTrue()
        assertThat(canOpenPendingDeepLink(listOf(TodoRoute, PlanRoute()))).isTrue()
        assertThat(canOpenPendingDeepLink(listOf(TodoRoute, SettingsRoute))).isTrue()
        assertThat(canOpenPendingDeepLink(listOf(TodoRoute, LoginRoute))).isFalse()
    }

    @Test
    fun `세션이 사라진 제품 백스택에서는 보류한 외부 진입을 열지 않는다`() {
        assertThat(
            canHandlePendingDeepLink(
                isSessionMissing = true,
                backStack = listOf(TodoRoute),
            ),
        ).isFalse()
        assertThat(
            canHandlePendingDeepLink(
                isSessionMissing = false,
                backStack = listOf(TodoRoute),
            ),
        ).isTrue()
    }

}
