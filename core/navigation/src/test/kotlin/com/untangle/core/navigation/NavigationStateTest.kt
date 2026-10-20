package com.untangle.core.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.SaverScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.Serializable
import org.junit.Test

class NavigationStateTest {

    private data object Key : NavKey

    private val saver = navigationStateSaver(
        topLevelRoots = listOf(Home, Detail("root")),
        overlayKeys = setOf(Overlay::class),
        preStartKeys = setOf(Splash::class),
    )

    @Test(expected = IllegalArgumentException::class)
    fun keyClassInTwoRoles_failsToCreate() {
        NavigationState(
            preStartStack = NavBackStack(),
            topLevelStack = NavBackStack(),
            subStacks = mapOf(Key::class to NavBackStack(Key)),
            overlayState = mutableStateOf(null),
            topLevelRoots = listOf(Key),
            overlayKeys = setOf(Key::class),
            preStartKeys = emptySet(),
        )
    }

    @Test
    fun savedState_restoresEveryStackTopLevelAndOverlay() {
        val restored = saver.restore(save(onSecondTopLevel()))

        assertThat(restored?.backStack).containsExactly(Home, Detail("a"), Detail("root")).inOrder()
        assertThat(restored?.topLevelStack).containsExactly(Home, Detail("root")).inOrder()
        assertThat(restored?.subStacks?.mapValues { it.value.toList() })
            .isEqualTo(mapOf(Home::class to listOf(Home, Detail("a")), Detail::class to listOf(Detail("root"))))
        assertThat(restored?.overlay).isEqualTo(Overlay)
    }

    @Test
    fun savedKeyWhoseClassIsGone_restoresNothing() {
        val saved = save(onSecondTopLevel()).replace(Detail::class.java.name, "com.untangle.removed.Detail")

        assertThat(saver.restore(saved)).isNull()
    }

    @Test
    fun savedWithAnotherTopLevelCount_restoresNothing() {
        val otherSaver = navigationStateSaver(listOf(Home), setOf(Overlay::class), setOf(Splash::class))

        assertThat(otherSaver.restore(save(onSecondTopLevel()))).isNull()
    }

    @Test
    fun savedWithAnotherTopLevelRoot_restoresNothing() {
        val otherSaver = navigationStateSaver(listOf(Home, Overlay), emptySet(), setOf(Splash::class))

        assertThat(otherSaver.restore(save(onSecondTopLevel()))).isNull()
    }

    @Test
    fun savedValueOfAnotherShape_restoresNothing() {
        assertThat(saver.restore(listOf("not", "a", "navigation state"))).isNull()
    }

    private fun save(state: NavigationState): String = with(saver) { SaverScope { true }.save(state) } as String

    private fun onSecondTopLevel() = NavigationState(
        preStartStack = NavBackStack(),
        topLevelStack = NavBackStack(Home, Detail("root")),
        subStacks = mapOf(Home::class to NavBackStack(Home, Detail("a")), Detail::class to NavBackStack(Detail("root"))),
        overlayState = mutableStateOf(Overlay),
        topLevelRoots = listOf(Home, Detail("root")),
        overlayKeys = setOf(Overlay::class),
        preStartKeys = setOf(Splash::class),
    )
}

// 저장값은 반사로 serializer를 찾으므로 private 키는 읽지 못한다.
@Serializable
internal data object Splash : NavKey

@Serializable
internal data object Home : NavKey

@Serializable
internal data class Detail(val id: String) : NavKey

@Serializable
internal data object Overlay : NavKey
