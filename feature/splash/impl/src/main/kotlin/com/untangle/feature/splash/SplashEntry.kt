package com.untangle.feature.splash

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.login.api.navigateToLogin
import com.untangle.feature.splash.api.SplashRoute as SplashNavKey

fun EntryProviderScope<NavKey>.splashEntry(navigator: Navigator) {
    entry<SplashNavKey> {
        SplashRoute(
            onNavigateToApp = navigator::removePreStartRoutes,
            onNavigateToLogin = navigator::navigateToLogin,
        )
    }
}
