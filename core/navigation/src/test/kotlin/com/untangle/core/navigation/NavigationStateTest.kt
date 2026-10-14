package com.untangle.core.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.key.SplashRoute
import org.junit.Test

class NavigationStateTest {

    @Test
    fun freshBackStack_startsWithSplashOnly() {
        val backStack = NavBackStack<NavKey>(*initialBackStackKeys())

        assertThat(backStack).containsExactly(SplashRoute)
    }
}
