package com.untangle.app.ui

import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.NoticeRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import org.junit.Test

class NavigationAnalyticsTest {

    @Test
    fun splashRoute_hasSplashScreenName() {
        assertThat(SplashRoute.analyticsScreenName()).isEqualTo("splash")
    }

    @Test
    fun loginRoute_hasLoginScreenName() {
        assertThat(LoginRoute.analyticsScreenName()).isEqualTo("login")
    }

    @Test
    fun todoRoute_keepsHomeScreenName() {
        assertThat(TodoRoute.analyticsScreenName()).isEqualTo("home")
    }

    @Test
    fun `notice route uses a stable screen name`() {
        assertThat(NoticeRoute.analyticsScreenName()).isEqualTo("notice")
    }

    @Test
    fun unregisteredRoute_keepsUnknownScreenName() {
        assertThat(UnregisteredRoute.analyticsScreenName()).isEqualTo("unknown")
    }
}

private data object UnregisteredRoute : NavKey
