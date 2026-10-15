package com.untangle.app.ui

import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.notice.api.NoticeNavKey
import com.untangle.feature.splash.api.SplashNavKey
import com.untangle.feature.todo.api.TodoNavKey
import org.junit.Test

class NavigationAnalyticsTest {

    @Test
    fun splashNavKey_hasSplashScreenName() {
        assertThat(SplashNavKey.analyticsScreenName()).isEqualTo("splash")
    }

    @Test
    fun loginNavKey_hasLoginScreenName() {
        assertThat(LoginNavKey.analyticsScreenName()).isEqualTo("login")
    }

    @Test
    fun todoNavKey_keepsHomeScreenName() {
        assertThat(TodoNavKey.analyticsScreenName()).isEqualTo("home")
    }

    @Test
    fun `notice route uses a stable screen name`() {
        assertThat(NoticeNavKey.analyticsScreenName()).isEqualTo("notice")
    }

    @Test
    fun unregisteredKey_keepsUnknownScreenName() {
        assertThat(UnregisteredRoute.analyticsScreenName()).isEqualTo("unknown")
    }
}

private data object UnregisteredRoute : NavKey
