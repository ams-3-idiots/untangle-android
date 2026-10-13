package com.untangle.app

import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import org.junit.Test

class MainActivityAnalyticsTest {
    @Test
    fun splashRoute_hasNoAppShellScreenName() {
        assertThat(SplashRoute.analyticsScreenName()).isNull()
    }

    @Test
    fun loginRoute_hasNoAppShellScreenName() {
        assertThat(LoginRoute.analyticsScreenName()).isNull()
    }

    @Test
    fun todoRoute_keepsHomeScreenName() {
        assertThat(TodoRoute.analyticsScreenName()).isEqualTo("home")
    }

    @Test
    fun unregisteredRoute_keepsUnknownScreenName() {
        assertThat(UnregisteredRoute.analyticsScreenName()).isEqualTo("unknown")
    }
}

private data object UnregisteredRoute : NavKey
