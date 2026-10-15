package com.untangle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.serialization.NavKeySerializer
import kotlinx.serialization.json.Json
import kotlin.reflect.KClass

/**
 * 키의 역할은 app이 넘긴 클래스 집합으로만 안다. 백스택과 [overlay]는 밖에 읽기 전용으로 내놓고
 * 바꾸는 일은 [Navigator]만 한다.
 */
class NavigationState internal constructor(
    internal val mutableBackStack: NavBackStack<NavKey>,
    private val overlayState: MutableState<NavKey?>,
    internal val startKey: NavKey,
    internal val topLevelKeys: Set<KClass<out NavKey>>,
    internal val overlayKeys: Set<KClass<out NavKey>>,
    internal val preStartKeys: Set<KClass<out NavKey>>,
) {
    init {
        val roles = topLevelKeys.toList() + overlayKeys + preStartKeys
        require(roles.size == roles.toSet().size) { "A key class belongs to more than one role: $roles" }
    }

    val backStack: List<NavKey> get() = mutableBackStack

    var overlay: NavKey?
        get() = overlayState.value
        internal set(value) {
            overlayState.value = value
        }
}

@Composable
fun rememberNavigationState(
    initialKey: NavKey,
    startKey: NavKey,
    topLevelKeys: Set<KClass<out NavKey>>,
    overlayKeys: Set<KClass<out NavKey>>,
    preStartKeys: Set<KClass<out NavKey>>,
): NavigationState {
    val backStack = rememberNavBackStack(initialKey)
    val overlay = rememberSaveable(saver = OverlaySaver) { mutableStateOf<NavKey?>(null) }
    return remember(backStack) {
        NavigationState(
            mutableBackStack = backStack,
            overlayState = overlay,
            startKey = startKey,
            topLevelKeys = topLevelKeys,
            overlayKeys = overlayKeys,
            preStartKeys = preStartKeys,
        )
    }
}

/**
 * NavKey는 kotlinx `@Serializable`이지 `Parcelable`/`java.io.Serializable`이 아니라
 * 기본 autoSaver가 Bundle에 담지 못한다 — 백스택과 같은 형식의 JSON 문자열로 저장해 프로세스 데스를 넘긴다.
 */
private val OverlaySaver: Saver<MutableState<NavKey?>, String> = Saver(
    save = { state -> state.value?.let { Json.encodeToString(NavKeySerializer(), it) } },
    restore = { encoded -> mutableStateOf<NavKey?>(Json.decodeFromString(NavKeySerializer(), encoded)) },
)
