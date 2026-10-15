package com.untangle.core.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import org.junit.Test

class NavigationStateTest {

    private data object Key : NavKey

    @Test(expected = IllegalArgumentException::class)
    fun keyClassInTwoRoles_failsToCreate() {
        NavigationState(
            mutableBackStack = NavBackStack(Key),
            overlayState = mutableStateOf(null),
            startKey = Key,
            topLevelKeys = setOf(Key::class),
            overlayKeys = setOf(Key::class),
            preStartKeys = emptySet(),
        )
    }
}
