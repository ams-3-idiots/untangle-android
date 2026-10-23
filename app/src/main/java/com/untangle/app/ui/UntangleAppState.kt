package com.untangle.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavKey
import com.untangle.app.navigation.TOP_LEVEL_NAV_ITEMS
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.rememberNavigationState
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.login.api.LoginNavKey
import kotlin.reflect.KClass

@Stable
internal class UntangleAppState(
    val navigator: Navigator,
    selectingTabsState: MutableState<Set<String>>,
) {
    // 탭마다 따로 둬야 떠나는 탭이 되돌린 false가 다른 탭의 값을 덮지 않는다.
    // Route는 첫 프레임 뒤에야 알리므로, 회전해도 선택이 남는 첫 프레임에 두 막대가 겹치지 않게 저장한다.
    private var selectingTabs by selectingTabsState

    fun setSelecting(tab: KClass<out NavKey>, selecting: Boolean) {
        selectingTabs = if (selecting) selectingTabs + tab.java.name else selectingTabs - tab.java.name
    }

    fun isSelecting(tab: KClass<out NavKey>): Boolean = tab.java.name in selectingTabs

    val topKey: NavKey? get() = navigator.state.backStack.lastOrNull()

    /** 시작 전 화면이면 null이다. 최상위 키는 탭 스택의 바닥에만 쌓이므로 백스택의 마지막 최상위 키가 지금 탭이다. */
    val currentTopLevel: NavKey?
        get() = navigator.state.backStack.lastOrNull { key -> TOP_LEVEL_NAV_ITEMS.keys.any { it::class == key::class } }

    val showBottomBar: Boolean
        get() = currentTopLevel.let { it != null && it == topKey && !isSelecting(it::class) }
}

@Composable
internal fun rememberUntangleAppState(initialKey: NavKey): UntangleAppState {
    val navigationState = rememberNavigationState(
        initialKey = initialKey,
        topLevelRoots = TOP_LEVEL_NAV_ITEMS.keys.toList(),
        backToOriginKeys = setOf(ChatNavKey::class),
        preStartKeys = setOf(LoginNavKey::class),
    )
    val selectingTabs = rememberSaveable(
        saver = listSaver<MutableState<Set<String>>, String>(save = { it.value.toList() }, restore = { mutableStateOf(it.toSet()) }),
    ) { mutableStateOf(emptySet()) }
    return remember(navigationState) { UntangleAppState(Navigator(navigationState), selectingTabs) }
}
