package com.untangle.core.navigation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.key.NoticeDetailRoute
import com.untangle.core.navigation.request.RequestKey

/**
 * [NavigationState]를 변이하는 **유일한** 지점. 키가 오버레이·탭·시작 전 화면인지는
 * [NavigationState]가 받은 클래스 집합으로 판단한다. 불변식 정본: navigation-conventions 스킬.
 */
class Navigator(val state: NavigationState) {

    private val backStack = state.mutableBackStack

    init {
        backStack.removeAll { it is NoticeDetailRoute }
    }

    /** 오버레이가 아닌 화면은 언제나 오버레이 없이 보이므로, 오버레이 키 말고는 열린 오버레이를 먼저 닫는다. */
    fun navigate(key: NavKey) {
        if (key::class in state.overlayKeys) {
            state.overlay = key
            return
        }
        dismissOverlay()
        val index = backStack.indexOfFirst { it.isSameDestination(key) }
        // 요청 없는 키(하단 탭 이동)가 쌓인 탭 키를 갈아 끼우면 아직 처리하지 않은 요청이 사라진다.
        val next = if (index >= 0 && (key as? RequestKey)?.request == null) backStack[index] else key
        when (index) {
            -1 -> backStack.add(next)
            0 -> while (backStack.size > 1) backStack.removeLastOrNull()
            else -> {
                backStack.removeAt(index)
                backStack.add(next)
            }
        }
    }

    fun replaceAll(key: NavKey) {
        dismissOverlay()
        backStack.clear()
        backStack.add(key)
    }

    fun removePreStartRoutes() {
        dismissOverlay()
        backStack.removeAll { it::class in state.preStartKeys }
        if (backStack.isEmpty()) {
            backStack.add(state.startKey)
        }
    }

    /** 홈(size ≤ 1)에서의 no-op은 의도 — 시스템이 back을 받아 앱을 종료한다(throw 금지). */
    fun goBack() {
        when {
            state.overlay != null -> state.overlay = null
            backStack.size <= 1 -> Unit
            else -> backStack.removeLastOrNull()
        }
    }

    fun dismissOverlay() {
        state.overlay = null
    }

    private fun NavKey.isSameDestination(other: NavKey): Boolean =
        if (this::class in state.tabKeys) this::class == other::class else this == other
}
