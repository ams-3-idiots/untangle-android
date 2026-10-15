package com.untangle.core.navigation

import androidx.compose.runtime.mutableIntStateOf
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
        tabRoots = listOf(Home, Detail("root")),
        overlayKeys = setOf(Overlay::class),
        preStartKeys = setOf(Splash::class),
    )

    @Test(expected = IllegalArgumentException::class)
    fun keyClassInTwoRoles_failsToCreate() {
        NavigationState(
            preStartStack = NavBackStack(),
            tabStacks = listOf(NavBackStack(Key)),
            currentTabState = mutableIntStateOf(0),
            overlayState = mutableStateOf(null),
            tabRoots = listOf(Key),
            overlayKeys = setOf(Key::class),
            preStartKeys = emptySet(),
        )
    }

    @Test
    fun savedState_restoresEveryStackTabAndOverlay() {
        val restored = saver.restore(save(onSecondTab()))

        assertThat(restored?.stacks?.map { it.toList() }).isEqualTo(listOf(emptyList(), listOf(Home, Detail("a")), listOf(Detail("root"))))
        assertThat(restored?.currentTab).isEqualTo(1)
        assertThat(restored?.overlay).isEqualTo(Overlay)
    }

    @Test
    fun savedKeyWhoseClassIsGone_restoresNothing() {
        val saved = save(onSecondTab()).replace(Detail::class.java.name, "com.untangle.removed.Detail")

        assertThat(saver.restore(saved)).isNull()
    }

    @Test
    fun savedWithAnotherTabCount_restoresNothing() {
        val otherSaver = navigationStateSaver(listOf(Home), setOf(Overlay::class), setOf(Splash::class))

        assertThat(otherSaver.restore(save(onSecondTab()))).isNull()
    }

    @Test
    fun savedValueOfAnotherShape_restoresNothing() {
        assertThat(saver.restore(listOf("not", "a", "navigation state"))).isNull()
    }

    private fun save(state: NavigationState): String = with(saver) { SaverScope { true }.save(state) } as String

    private fun onSecondTab() = NavigationState(
        preStartStack = NavBackStack(),
        tabStacks = listOf(NavBackStack(Home, Detail("a")), NavBackStack(Detail("root"))),
        currentTabState = mutableIntStateOf(1),
        overlayState = mutableStateOf(Overlay),
        tabRoots = listOf(Home, Detail("root")),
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
