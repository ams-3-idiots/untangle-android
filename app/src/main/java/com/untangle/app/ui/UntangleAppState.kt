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
import com.untangle.core.navigation.rememberNavigationState
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.todo.api.TodoNavKey

@Stable
internal class UntangleAppState(
    val navigator: Navigator,
    todoSelectingState: MutableState<Boolean>,
    startTabPending: Boolean,
) {
    // 선택 모드에선 할 일 탭의 동작 막대가 하단 바를 대신한다. Route는 첫 프레임 뒤에야 알리므로, 회전해도
    // 선택이 남는 첫 프레임에 두 막대가 겹치지 않게 저장한다.
    var todoSelecting by todoSelectingState

    /** 시작 탭 판정을 기다린다. 그동안 콜드 스타트는 스플래시를, 로그인 직후는 로그인 화면을 그대로 둔다. */
    var isStartTabPending by mutableStateOf(startTabPending)

    fun onLoginCompleted() {
        isStartTabPending = true
    }

    val topKey: NavKey? get() = navigator.state.backStack.lastOrNull()

    /** 시작 전 화면이면 null이다. 최상위 키는 탭 스택의 바닥에만 쌓이므로 백스택의 마지막 최상위 키가 지금 탭이다. */
    val currentTopLevel: NavKey?
        get() = navigator.state.backStack.lastOrNull { key -> TOP_LEVEL_NAV_ITEMS.keys.any { it::class == key::class } }

    val showBottomBar: Boolean
        get() = currentTopLevel.let { it != null && it == topKey && !(it is TodoNavKey && todoSelecting) }
}

@Composable
internal fun rememberUntangleAppState(initialKey: NavKey): UntangleAppState {
    val navigationState = rememberNavigationState(
        initialKey = initialKey,
        topLevelRoots = TOP_LEVEL_NAV_ITEMS.keys.toList(),
        backToOriginKeys = setOf(ChatNavKey::class),
        preStartKeys = setOf(LoginNavKey::class),
    )
    val todoSelecting = rememberSaveable { mutableStateOf(false) }
    return remember(navigationState) {
        // 되살린 상태는 사용자가 보던 화면이라 판정하지 않는다. 읽지 못해 버린 상태는 처음 여는 앱과 같다.
        val startTabPending = !navigationState.isRestored && !navigationState.isPreStart
        UntangleAppState(Navigator(navigationState), todoSelecting, startTabPending)
    }
}
