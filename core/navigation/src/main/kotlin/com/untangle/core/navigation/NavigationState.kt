package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.reflect.KClass

/**
 * 키의 역할은 app이 넘긴 최상위 루트와 클래스 집합으로만 안다. 그려지는 키와 [overlay]는 밖에 읽기 전용으로 내놓고
 * 바꾸는 일은 [Navigator]만 한다.
 */
class NavigationState internal constructor(
    internal val preStartStack: NavBackStack<NavKey>,
    internal val topLevelStacks: List<NavBackStack<NavKey>>,
    currentTopLevelState: MutableIntState,
    private val overlayState: MutableState<NavKey?>,
    internal val topLevelRoots: List<NavKey>,
    internal val overlayKeys: Set<KClass<out NavKey>>,
    internal val preStartKeys: Set<KClass<out NavKey>>,
) {
    internal val topLevelKeys: List<KClass<out NavKey>> = topLevelRoots.map { it::class }

    init {
        val roles = topLevelKeys + overlayKeys + preStartKeys
        require(roles.size == roles.toSet().size) { "A key class belongs to more than one role: $roles" }
    }

    internal var currentTopLevel: Int by currentTopLevelState

    /** 0번은 시작 전 스택, 그 뒤는 최상위 루트 순서의 스택이다. */
    internal val stacks: List<List<NavKey>> get() = listOf(preStartStack) + topLevelStacks

    /** 그릴 [stacks]의 번호. 시작 전 화면이 있으면 그것만, 없으면 시작 탭 스택 뒤에 지금 탭 스택을 잇는다. */
    internal val stacksInUse: List<Int> get() = if (isPreStart) listOf(0) else listOf(1, 1 + currentTopLevel).distinct()

    /** 그려지는 키를 그리는 순서대로 이은 것. */
    val backStack: List<NavKey> get() = stacksInUse.flatMap { stacks[it] }

    val isPreStart: Boolean get() = preStartStack.isNotEmpty()

    var overlay: NavKey?
        get() = overlayState.value
        internal set(value) {
            overlayState.value = value
        }
}

/**
 * [initialKey]는 시작 전 목적지다. 탭 스택은 시작 전 화면을 떠날 때 루트로 채운다. 첫 최상위 루트가 시작 탭이다.
 * 저장된 상태를 하나라도 읽지 못하면 전부 버리고 [initialKey]부터 시작한다.
 */
@Composable
fun rememberNavigationState(
    initialKey: NavKey,
    topLevelRoots: List<NavKey>,
    overlayKeys: Set<KClass<out NavKey>>,
    preStartKeys: Set<KClass<out NavKey>>,
): NavigationState = rememberSaveable(saver = navigationStateSaver(topLevelRoots, overlayKeys, preStartKeys)) {
    NavigationState(
        preStartStack = NavBackStack(initialKey),
        topLevelStacks = topLevelRoots.map { NavBackStack() },
        currentTopLevelState = mutableIntStateOf(0),
        overlayState = mutableStateOf(null),
        topLevelRoots = topLevelRoots,
        overlayKeys = overlayKeys,
        preStartKeys = preStartKeys,
    )
}

// 스택마다 따로 저장하면 하나만 읽지 못했을 때 나머지와 어긋난 상태가 남는다.
private val SavedSerializer = TripleSerializer(
    ListSerializer(ListSerializer(NavKeySerializer<NavKey>())),
    Int.serializer(),
    NavKeySerializer<NavKey>().nullable,
)

internal fun navigationStateSaver(
    topLevelRoots: List<NavKey>,
    overlayKeys: Set<KClass<out NavKey>>,
    preStartKeys: Set<KClass<out NavKey>>,
): Saver<NavigationState, Any> = Saver(
    save = { state -> Json.encodeToString(SavedSerializer, Triple(state.stacks, state.currentTopLevel, state.overlay)) },
    restore = { saved ->
        try {
            val (stacks, currentTopLevel, overlay) = Json.decodeFromString(SavedSerializer, saved as String)
            require(stacks.size == 1 + topLevelRoots.size && currentTopLevel in topLevelRoots.indices)
            NavigationState(
                preStartStack = NavBackStack(*stacks[0].toTypedArray()),
                topLevelStacks = stacks.drop(1).map { NavBackStack(*it.toTypedArray()) },
                currentTopLevelState = mutableIntStateOf(currentTopLevel),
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
    val entriesByStack = state.stacks.map { stack ->
        rememberDecoratedNavEntries(
            backStack = stack,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                rememberViewModelStoreNavEntryDecorator<NavKey>(),
            ),
            entryProvider = entryProvider,
        )
    }
    return state.stacksInUse.flatMap { entriesByStack[it] }
}
