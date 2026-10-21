package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.runtime.serialization.NavKeySerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.TripleSerializer
import kotlinx.serialization.builtins.nullable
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

/**
 * [initialKey]는 시작 전 목적지 또는 최상위 제품 목적지다. 첫 최상위 루트가 시작 탭이다.
 * 저장된 상태를 하나라도 읽지 못하면 전부 버리고 [initialKey]부터 시작한다.
 */
@Composable
fun rememberNavigationState(
    initialKey: NavKey,
    topLevelRoots: List<NavKey>,
    overlayKeys: Set<KClass<out NavKey>>,
    preStartKeys: Set<KClass<out NavKey>>,
): NavigationState = rememberSaveable(saver = navigationStateSaver(topLevelRoots, overlayKeys, preStartKeys)) {
    createNavigationState(initialKey, topLevelRoots, overlayKeys, preStartKeys)
}

internal fun createNavigationState(
    initialKey: NavKey,
    topLevelRoots: List<NavKey>,
    overlayKeys: Set<KClass<out NavKey>>,
    preStartKeys: Set<KClass<out NavKey>>,
): NavigationState {
    require(topLevelRoots.isNotEmpty()) { "At least one top-level root is required" }
    require(initialKey::class in preStartKeys || topLevelRoots.any { it::class == initialKey::class }) {
        "The initial key must be a pre-start or top-level destination: $initialKey"
    }
    return NavigationState(
        preStartStack = NavBackStack(),
        topLevelStack = NavBackStack(),
        subStacks = topLevelRoots.associate { it::class to NavBackStack() },
        overlayState = mutableStateOf(null),
        topLevelRoots = topLevelRoots,
        overlayKeys = overlayKeys,
        preStartKeys = preStartKeys,
    ).also { Navigator(it).replaceAll(initialKey) }
}

// 스택마다 따로 저장하면 하나만 읽지 못했을 때 나머지와 어긋난 상태가 남는다.
private val SavedSerializer = TripleSerializer(
    ListSerializer(ListSerializer(NavKeySerializer<NavKey>())),
    ListSerializer(NavKeySerializer<NavKey>()),
    NavKeySerializer<NavKey>().nullable,
)

/** 저장값의 스택 목록은 0번이 시작 전 스택이고 그 뒤는 최상위 루트 순서의 탭 스택이다. */
internal fun navigationStateSaver(
    topLevelRoots: List<NavKey>,
    overlayKeys: Set<KClass<out NavKey>>,
    preStartKeys: Set<KClass<out NavKey>>,
): Saver<NavigationState, Any> = Saver(
    save = { state ->
        val stacks = listOf(state.preStartStack) + topLevelRoots.map { state.subStacks.getValue(it::class) }
        Json.encodeToString(SavedSerializer, Triple(stacks, state.topLevelStack, state.overlay))
    },
    restore = { saved ->
        try {
            val (stacks, topLevel, overlay) = Json.decodeFromString(SavedSerializer, saved as String)
            val rootClasses = topLevelRoots.map { it::class }
            require(stacks.size == 1 + topLevelRoots.size && topLevel.all { it::class in rootClasses })
            NavigationState(
                preStartStack = NavBackStack(*stacks[0].toTypedArray()),
                topLevelStack = NavBackStack(*topLevel.toTypedArray()),
                subStacks = rootClasses.zip(stacks.drop(1)) { root, stack -> root to NavBackStack(*stack.toTypedArray()) }.toMap(),
                overlayState = mutableStateOf(overlay),
                topLevelRoots = topLevelRoots,
                overlayKeys = overlayKeys,
                preStartKeys = preStartKeys,
            )
        } catch (e: Exception) {
            null
        }
    },
)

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
