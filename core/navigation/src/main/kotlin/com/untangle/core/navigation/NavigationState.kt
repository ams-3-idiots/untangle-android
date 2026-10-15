package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.runtime.serialization.NavKeySerializer
import kotlinx.serialization.json.Json
import kotlin.reflect.KClass

/**
 * 키의 역할은 app이 넘긴 최상위 루트와 클래스 집합으로만 안다. 그려지는 키와 [overlay]는 밖에 읽기 전용으로 내놓고
 * 바꾸는 일은 [Navigator]만 한다.
 */
class NavigationState internal constructor(
    internal val preStartStack: NavBackStack<NavKey>,
    /** 그리는 최상위 루트. 시작 탭 루트 하나이거나 그 뒤에 지금 탭 루트가 온다. 요청은 그 탭 스택에만 두고 여기에는 루트만 넣는다. */
    internal val topLevelStack: NavBackStack<NavKey>,
    internal val subStacks: Map<KClass<out NavKey>, NavBackStack<NavKey>>,
    private val overlayState: MutableState<NavKey?>,
    internal val topLevelRoots: List<NavKey>,
    internal val overlayKeys: Set<KClass<out NavKey>>,
    internal val preStartKeys: Set<KClass<out NavKey>>,
) {
    init {
        val roles = topLevelRoots.map { it::class } + overlayKeys + preStartKeys
        require(roles.size == roles.toSet().size) { "A key class belongs to more than one role: $roles" }
    }

    /** 그릴 스택을 그리는 순서대로 고른다. 시작 전 화면이 있으면 그것만, 없으면 [topLevelStack]의 루트 순서대로 탭 스택을. */
    internal fun <T> inUse(preStart: T, subStack: (KClass<out NavKey>) -> T): List<T> =
        if (isPreStart) listOf(preStart) else topLevelStack.map { subStack(it::class) }

    /** 그려지는 키를 그리는 순서대로 이은 것. */
    val backStack: List<NavKey> get() = inUse(preStartStack) { subStacks.getValue(it) }.flatten()

    val isPreStart: Boolean get() = preStartStack.isNotEmpty()

    var overlay: NavKey?
        get() = overlayState.value
        internal set(value) {
            overlayState.value = value
        }
}

/** [initialKey]는 시작 전 목적지다. 탭 스택은 시작 전 화면을 떠날 때 루트로 채운다. 첫 최상위 루트가 시작 탭이다. */
@Composable
fun rememberNavigationState(
    initialKey: NavKey,
    topLevelRoots: List<NavKey>,
    overlayKeys: Set<KClass<out NavKey>>,
    preStartKeys: Set<KClass<out NavKey>>,
): NavigationState {
    val preStartStack = rememberNavBackStack(initialKey)
    val topLevelStack = rememberNavBackStack()
    // 탭 수가 고정이라 반복 안에서 불러도 저장 위치가 바뀌지 않는다.
    val subStacks = topLevelRoots.associate { it::class to rememberNavBackStack() }
    val overlay = rememberSaveable(saver = OverlaySaver) { mutableStateOf<NavKey?>(null) }
    return remember(preStartStack) {
        NavigationState(
            preStartStack = preStartStack,
            topLevelStack = topLevelStack,
            subStacks = subStacks,
            overlayState = overlay,
            topLevelRoots = topLevelRoots,
            overlayKeys = overlayKeys,
            preStartKeys = preStartKeys,
        )
    }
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

/**
 * NavKey는 kotlinx `@Serializable`이지 `Parcelable`/`java.io.Serializable`이 아니라
 * 기본 autoSaver가 Bundle에 담지 못한다 — 백스택과 같은 형식의 JSON 문자열로 저장해 프로세스 데스를 넘긴다.
 */
private val OverlaySaver: Saver<MutableState<NavKey?>, String> = Saver(
    save = { state -> state.value?.let { Json.encodeToString(NavKeySerializer(), it) } },
    restore = { encoded -> mutableStateOf<NavKey?>(Json.decodeFromString(NavKeySerializer(), encoded)) },
)
