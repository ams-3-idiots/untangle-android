package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import kotlin.reflect.KClass

/**
 * 키의 역할은 app이 넘긴 최상위 루트와 클래스 집합으로만 안다. 그려지는 키는 밖에 읽기 전용으로 내놓고
 * 바꾸는 일은 [Navigator]만 한다.
 */
class NavigationState internal constructor(
    internal val preStartStack: NavBackStack<NavKey>,
    /**
     * 그리는 최상위 루트. 시작 탭 루트 뒤에 지금 탭 루트가 오고, [backToOriginKeys]의 탭이면 그 사이에 출발 탭 루트가
     * 남는다. 요청은 그 탭 스택에만 두고 여기에는 루트만 넣는다.
     */
    internal val topLevelStack: NavBackStack<NavKey>,
    internal val subStacks: Map<KClass<out NavKey>, NavBackStack<NavKey>>,
    internal val topLevelRoots: List<NavKey>,
    /** 루트에서 뒤로 가면 시작 탭이 아니라 들어오기 직전의 탭으로 돌아가는 탭. */
    internal val backToOriginKeys: Set<KClass<out NavKey>>,
    internal val preStartKeys: Set<KClass<out NavKey>>,
) {
    init {
        val rootClasses = topLevelRoots.map { it::class }
        val roles = rootClasses + preStartKeys
        require(roles.size == roles.toSet().size) { "A key class belongs to more than one role: $roles" }
        require(backToOriginKeys.all { it in rootClasses.drop(1) }) { "Not a non-start top level: $backToOriginKeys" }
    }

    /** 그릴 스택을 그리는 순서대로 고른다. 시작 전 화면이 있으면 그것만, 없으면 [topLevelStack]의 루트 순서대로 탭 스택을. */
    internal fun <T> inUse(preStart: T, subStack: (KClass<out NavKey>) -> T): List<T> =
        if (isPreStart) listOf(preStart) else topLevelStack.map { subStack(it::class) }

    /** 그려지는 키를 그리는 순서대로 이은 것. */
    val backStack: List<NavKey> get() = inUse(preStartStack) { subStacks.getValue(it) }.flatten()

    val isPreStart: Boolean get() = preStartStack.isNotEmpty()
}

/**
 * [initialKey]는 시작 전 목적지 또는 최상위 제품 목적지다. 첫 최상위 루트가 시작 탭이다.
 * 스택마다 [rememberNavBackStack]이 저장·복원하고, 복원된 스택이 있으면 [initialKey]를 쓰지 않는다.
 */
@Composable
fun rememberNavigationState(
    initialKey: NavKey,
    topLevelRoots: List<NavKey>,
    backToOriginKeys: Set<KClass<out NavKey>>,
    preStartKeys: Set<KClass<out NavKey>>,
): NavigationState {
    val preStartStack = rememberNavBackStack()
    val topLevelStack = rememberNavBackStack()
    // 저장 키를 탭 클래스 이름으로 묶어, 탭 순서가 바뀌어도 다른 탭의 스택을 받지 않는다. key()는 값의 hashCode로
    // 저장 키를 만들므로 프로세스마다 달라지는 KClass가 아니라 이름 문자열을 넘긴다.
    val subStacks = topLevelRoots.associate { root ->
        root::class to key(root::class.java.name) { rememberNavBackStack() }
    }
    return remember {
        NavigationState(preStartStack, topLevelStack, subStacks, topLevelRoots, backToOriginKeys, preStartKeys)
            .also { it.startAt(initialKey) }
    }
}

/** 처음 만든 상태만 [initialKey]로 채운다. 복원된 상태는 시작 전 스택이나 [NavigationState.topLevelStack]이 비어 있지 않다. */
internal fun NavigationState.startAt(initialKey: NavKey) {
    if (preStartStack.isEmpty() && topLevelStack.isEmpty()) Navigator(this).replaceAll(initialKey)
}

/**
 * `NavDisplay`에 넘길 entry. 그려지지 않는 스택도 매번 꾸며야 그 스택의 entry가 빠진 것으로 보이지 않아
 * ViewModel과 저장 상태가 남는다. 데코레이터는 스택마다 따로 둔다.
 */
@Composable
fun rememberStackEntries(
    state: NavigationState,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
): List<NavEntry<NavKey>> {
    val preStartEntries = rememberEntries(state.preStartStack, entryProvider)
    val subStackEntries = state.subStacks.mapValues { (_, stack) -> rememberEntries(stack, entryProvider) }
    return state.inUse(preStartEntries) { subStackEntries.getValue(it) }.flatten()
}

@Composable
private fun rememberEntries(
    stack: NavBackStack<NavKey>,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
): List<NavEntry<NavKey>> = rememberDecoratedNavEntries(
    backStack = stack,
    entryDecorators = listOf(
        rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
        rememberViewModelStoreNavEntryDecorator<NavKey>(),
    ),
    entryProvider = entryProvider,
)
