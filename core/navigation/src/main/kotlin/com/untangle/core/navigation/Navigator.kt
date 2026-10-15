package com.untangle.core.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.key.NoticeDetailRoute
import com.untangle.core.navigation.request.RequestKey

/**
 * [NavigationState]를 변이하는 **유일한** 지점. 키가 오버레이·탭·시작 전 화면인지는
 * [NavigationState]가 받은 탭 루트와 클래스 집합으로 판단한다. 불변식 정본: navigation-conventions 스킬.
 */
class Navigator(val state: NavigationState) {

    private val currentStack: NavBackStack<NavKey>
        get() = if (state.isPreStart) state.preStartStack else state.tabStacks[state.currentTab]

    init {
        (state.tabStacks + listOf(state.preStartStack)).forEach { stack -> stack.removeAll { it is NoticeDetailRoute } }
    }

    /** 오버레이가 아닌 화면은 언제나 오버레이 없이 보이므로, 오버레이 키 말고는 열린 오버레이를 먼저 닫는다. */
    fun navigate(key: NavKey) {
        if (key::class in state.overlayKeys) {
            state.overlay = key
            return
        }
        dismissOverlay()
        val tab = state.tabKeys.indexOf(key::class)
        if (tab >= 0) {
            state.currentTab = tab
            // 요청 없는 키(하단 탭 이동)로 스택을 바꾸면 아직 처리하지 않은 요청이 사라진다.
            if ((key as? RequestKey)?.request != null) {
                state.tabStacks[tab].clear()
                state.tabStacks[tab].add(key)
            }
            return
        }
        // 같은 키가 두 탭 스택에 있으면 이어 그린 목록에 contentKey가 두 번 들어가 Navigation 3가 앱을 닫는다.
        state.tabStacks.forEach { it.remove(key) }
        currentStack.add(key)
    }

    fun replaceAll(key: NavKey) {
        dismissOverlay()
        state.preStartStack.clear()
        // 같은 프레임에 루트를 다시 넣으면 탭 entry가 빠지지 않아 ViewModel과 저장 상태가 남는다.
        state.tabStacks.forEach { it.clear() }
        state.currentTab = 0
        if (key::class in state.preStartKeys) {
            state.preStartStack.add(key)
        } else {
            fillTabRoots()
            navigate(key)
        }
    }

    fun removePreStartRoutes() {
        dismissOverlay()
        state.preStartStack.clear()
        fillTabRoots()
    }

    /** 시작 탭 루트에서의 no-op은 의도 — 시스템이 back을 받아 앱을 종료한다(throw 금지). */
    fun goBack() {
        val stack = currentStack
        when {
            state.overlay != null -> state.overlay = null
            stack.size > 1 -> stack.removeLastOrNull()
            !state.isPreStart && state.currentTab != 0 -> state.currentTab = 0
        }
    }

    fun dismissOverlay() {
        state.overlay = null
    }

    private fun fillTabRoots() {
        state.tabStacks.forEachIndexed { tab, stack -> if (stack.isEmpty()) stack.add(state.tabRoots[tab]) }
    }
}
