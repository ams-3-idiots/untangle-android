package com.untangle.app

import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import org.junit.Test

class StartupNotificationPermissionTest {

    @Test
    fun `스플래시와 로그인에서는 알림 권한을 요청하지 않는다`() {
        assertThat(shouldRequestNotificationPermission(true, listOf(SplashRoute))).isFalse()
        assertThat(shouldRequestNotificationPermission(true, listOf(LoginRoute))).isFalse()
    }

    @Test
    fun `제품 백스택이 준비되고 요청이 남았을 때만 알림 권한을 요청한다`() {
        assertThat(shouldRequestNotificationPermission(true, listOf(TodoRoute))).isTrue()
        assertThat(shouldRequestNotificationPermission(false, listOf(TodoRoute))).isFalse()
    }
}
