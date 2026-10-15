package com.untangle.core.navigation

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import org.junit.Test

class NavigationStateTest {

    private data object Key : NavKey

    @Test(expected = IllegalArgumentException::class)
    fun keyClassInTwoRoles_failsToCreate() {
        NavigationState(
            preStartStack = NavBackStack(),
            tabStacks = listOf(NavBackStack(Key)),
            currentTabState = mutableIntStateOf(0),
            overlayState = mutableStateOf(null),
            tabRoots = listOf(Key),
            overlayKeys = setOf(Key::class),
            preStartKeys = emptySet(),
        )
    }
}
