package com.untangle.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavKey
import com.untangle.app.navigation.TOP_LEVEL_NAV_ITEMS
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.key.ChatRoute
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import com.untangle.core.navigation.key.TopLevelRoute
import com.untangle.core.navigation.rememberNavigationState

@Stable
internal class UntangleAppState(
    val navigator: Navigator,
    todoSelectingState: MutableState<Boolean>,
) {
    // 선택 모드에선 할 일 탭의 동작 막대가 하단 바를 대신한다. Route는 첫 프레임 뒤에야 알리므로, 회전해도
    // 선택이 남는 첫 프레임에 두 막대가 겹치지 않게 저장한다.
    var todoSelecting by todoSelectingState

    val topKey: NavKey? get() = navigator.state.backStack.lastOrNull()

    /** 시작 전 화면이면 null이다. 최상위 키는 탭 스택의 바닥에만 쌓이므로 백스택의 마지막 최상위 키가 지금 탭이다. */
    val currentTopLevel: NavKey?
        get() = navigator.state.backStack.lastOrNull { it is TopLevelRoute }

    val showBottomBar: Boolean
        get() = topKey.let { it is TopLevelRoute && !(it is TodoRoute && todoSelecting) }
}

@Composable
internal fun rememberUntangleAppState(): UntangleAppState {
    val navigationState = rememberNavigationState(
        initialKey = SplashRoute,
        topLevelRoots = TOP_LEVEL_NAV_ITEMS.keys.toList(),
        overlayKeys = setOf(ChatRoute::class),
        preStartKeys = setOf(SplashRoute::class, LoginRoute::class),
    )
    val todoSelecting = rememberSaveable { mutableStateOf(false) }
    return remember(navigationState) { UntangleAppState(Navigator(navigationState), todoSelecting) }
}
