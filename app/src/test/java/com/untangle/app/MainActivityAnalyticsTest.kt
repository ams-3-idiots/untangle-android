package com.untangle.app

import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import org.junit.Test

class MainActivityAnalyticsTest {
    @Test
    fun splashRoute_hasSplashScreenName() {
        assertThat(SplashRoute.analyticsScreenName()).isEqualTo("splash")
    }

    @Test
    fun loginRoute_hasLoginScreenName() {
        assertThat(LoginRoute.analyticsScreenName()).isEqualTo("login")
    }

    @Test
    fun rootGateLogin_hasLoginScreenName() {
        assertThat(MainActivityUiState.Login.rootGateAnalyticsScreenName()).isEqualTo("login")
    }

    @Test
    fun nonLoginRootGateStages_haveNoScreenName() {
        assertThat(MainActivityUiState.Loading.rootGateAnalyticsScreenName()).isNull()
        assertThat(MainActivityUiState.App.rootGateAnalyticsScreenName()).isNull()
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
