package com.untangle.app.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.rememberStackEntries
import com.untangle.core.navigation.util.popTransition
import com.untangle.core.navigation.util.predictivePopTransition
import com.untangle.core.navigation.util.pushTransition
import com.untangle.feature.splash.api.SplashNavKey

@Composable
internal fun AppNavDisplay(
    navigator: Navigator,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    padding: PaddingValues,
) {
    val splashContentKey = entryProvider(SplashNavKey).contentKey
    NavDisplay(
        // 콘텐츠 wrapper는 데코레이터보다 먼저 만들어야 저장 상태 키가 중복되지 않는다.
        entries = rememberStackEntries(navigator.state) { key ->
            val entry = entryProvider(key)
            NavEntry(navEntry = entry) {
                if (entry.contentKey == splashContentKey) {
                    entry.Content()
                } else {
                    Box(modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
                        entry.Content()
                    }
                }
            }
        },
        onBack = navigator::goBack,
        transitionSpec = { withoutSplashMotion(splashContentKey) { pushTransition().invoke(this) } },
        popTransitionSpec = { withoutSplashMotion(splashContentKey) { popTransition().invoke(this) } },
        predictivePopTransitionSpec = { edge ->
            withoutSplashMotion(splashContentKey) { predictivePopTransition().invoke(this, edge) }
        },
    )
}

private fun AnimatedContentTransitionScope<Scene<NavKey>>.withoutSplashMotion(
    splashContentKey: Any,
    motion: () -> ContentTransform,
): ContentTransform = if (
    initialState.entries.any { it.contentKey == splashContentKey } ||
    targetState.entries.any { it.contentKey == splashContentKey }
) {
    EnterTransition.None togetherWith ExitTransition.None
} else {
    motion()
}
