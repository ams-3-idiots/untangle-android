package com.untangle.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.NavDisplay
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.rememberStackEntries
import com.untangle.core.navigation.util.popTransition
import com.untangle.core.navigation.util.predictivePopTransition
import com.untangle.core.navigation.util.pushTransition

@Composable
internal fun AppNavDisplay(
    navigator: Navigator,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    padding: PaddingValues,
) {
    NavDisplay(
        entries = rememberStackEntries(navigator.state) { key ->
            val entry = entryProvider(key)
            NavEntry(navEntry = entry) {
                Box(modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
                    entry.Content()
                }
            }
        },
        onBack = navigator::goBack,
        transitionSpec = pushTransition(),
        popTransitionSpec = popTransition(),
        predictivePopTransitionSpec = predictivePopTransition(),
    )
}
