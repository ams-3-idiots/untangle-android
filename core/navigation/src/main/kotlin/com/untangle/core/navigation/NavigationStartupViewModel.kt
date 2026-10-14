package com.untangle.core.navigation

import androidx.lifecycle.ViewModel
import com.untangle.core.navigation.key.SplashRoute

internal class NavigationStartupViewModel : ViewModel() {
    private var isInitialized = false

    fun initialize(navigator: Navigator) {
        if (isInitialized) return
        if (navigator.state.currentKey != SplashRoute) {
            navigator.navigate(SplashRoute)
        }
        isInitialized = true
    }
}
