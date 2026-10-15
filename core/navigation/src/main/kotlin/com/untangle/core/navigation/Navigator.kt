package com.untangle.core.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.request.RequestKey

/**
 * [NavigationState]를 변이하는 **유일한** 지점. 키가 오버레이·최상위 목적지·시작 전 화면인지는
 * [NavigationState]가 받은 최상위 루트와 클래스 집합으로 판단한다. 불변식 정본: navigation-conventions 스킬.
 */
class Navigator(val state: NavigationState) {

    private val currentStack: NavBackStack<NavKey>
        get() = if (state.isPreStart) state.preStartStack else state.subStacks.getValue(state.topLevelStack.last()::class)

    /** 오버레이가 아닌 화면은 언제나 오버레이 없이 보이므로, 오버레이 키 말고는 열린 오버레이를 먼저 닫는다. */
    fun navigate(key: NavKey) {
        if (key::class in state.overlayKeys) {
            state.overlay = key
            return
        }
        dismissOverlay()
        val subStack = state.subStacks[key::class]
        if (subStack != null) {
            showTopLevel(key)
            // 요청 없는 키(하단 탭 이동)로 스택을 바꾸면 아직 처리하지 않은 요청이 사라진다.
            if ((key as? RequestKey)?.request != null) {
                subStack.clear()
                subStack.add(key)
            }
            return
        }
        // 같은 키가 두 탭 스택에 있으면 이어 그린 목록에 contentKey가 두 번 들어가 Navigation 3가 앱을 닫는다.
        state.subStacks.values.forEach { it.remove(key) }
        currentStack.add(key)
    }

    fun replaceAll(key: NavKey) {
        dismissOverlay()
        state.preStartStack.clear()
        // 같은 프레임에 루트를 다시 넣으면 탭 entry가 빠지지 않아 ViewModel과 저장 상태가 남는다.
        state.subStacks.values.forEach { it.clear() }
        state.topLevelStack.clear()
        if (key::class in state.preStartKeys) {
            state.preStartStack.add(key)
        } else {
            fillTopLevelRoots()
            navigate(key)
        }
    }

    fun removePreStartRoutes() {
        dismissOverlay()
        state.preStartStack.clear()
        fillTopLevelRoots()
    }

    /** 시작 탭 루트에서의 no-op은 의도 — 시스템이 back을 받아 앱을 종료한다(throw 금지). */
    fun goBack() {
        val stack = currentStack
        when {
            state.overlay != null -> state.overlay = null
            stack.size > 1 -> stack.removeLastOrNull()
            !state.isPreStart && state.topLevelStack.size > 1 -> state.topLevelStack.removeLastOrNull()
        }
    }

    fun dismissOverlay() {
        state.overlay = null
    }

    private fun showTopLevel(key: NavKey) {
        val start = state.topLevelRoots.first()
        state.topLevelStack.apply {
            clear()
            add(start)
            if (key::class != start::class) add(state.topLevelRoots.first { it::class == key::class })
        }
    }

    private fun fillTopLevelRoots() {
        state.topLevelRoots.forEach { root -> state.subStacks.getValue(root::class).apply { if (isEmpty()) add(root) } }
        if (state.topLevelStack.isEmpty()) state.topLevelStack.add(state.topLevelRoots.first())
    }
}
