package com.untangle.core.navigation

import androidx.compose.runtime.saveable.SaverScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.request.NavRequest
import com.untangle.core.navigation.request.RequestKey
import kotlinx.serialization.Serializable
import org.junit.Test

class NavigationStateTest {

    private data object Key : NavKey

    private val saver = navigationStateSaver(
        topLevelRoots = listOf(Home, Chat, ProductTab()),
        backToOriginKeys = setOf(Chat::class),
        preStartKeys = setOf(Login::class),
    )

    @Test(expected = IllegalArgumentException::class)
    fun keyClassInTwoRoles_failsToCreate() {
        NavigationState(
            preStartStack = NavBackStack(),
            topLevelStack = NavBackStack(),
            subStacks = mapOf(Key::class to NavBackStack(Key)),
            topLevelRoots = listOf(Key),
            backToOriginKeys = emptySet(),
            preStartKeys = setOf(Key::class),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun startTabReturningToOrigin_failsToCreate() {
        NavigationState(
            preStartStack = NavBackStack(),
            topLevelStack = NavBackStack(),
            subStacks = mapOf(Key::class to NavBackStack(Key)),
            topLevelRoots = listOf(Key),
            backToOriginKeys = setOf(Key::class),
            preStartKeys = emptySet(),
        )
    }

    @Test
    fun savedState_restoresEveryStackAndTopLevel() {
        val restored = saver.restore(save(onSecondTopLevel()))

        assertThat(restored?.isRestored).isTrue()
        assertThat(restored?.isPreStart).isFalse()
        assertThat(restored?.preStartStack).isEmpty()
        assertThat(restored?.backStack)
            .containsExactly(Home, Detail("home"), ProductTab(NavigationRequest("saved")), Detail("tab")).inOrder()
        assertThat(restored?.topLevelStack).containsExactly(Home, ProductTab()).inOrder()
        assertThat(restored?.subStacks?.mapValues { it.value.toList() })
            .isEqualTo(
                mapOf(
                    Home::class to listOf(Home, Detail("home")),
                    Chat::class to listOf(Chat),
                    ProductTab::class to listOf(ProductTab(NavigationRequest("saved")), Detail("tab")),
                ),
            )
    }

    @Test
    fun savedStateOnBackToOriginTab_goesBackToTheTabItWasEnteredFrom() {
        val onChat = onSecondTopLevel().also { Navigator(it).navigate(Chat) }
        val restored = checkNotNull(saver.restore(save(onChat)))

        assertThat(restored.backStack.last()).isEqualTo(Chat)
        Navigator(restored).goBack()

        assertThat(restored.backStack)
            .containsExactly(Home, Detail("home"), ProductTab(NavigationRequest("saved")), Detail("tab")).inOrder()
    }

    @Test
    fun savedStateOnBackToOriginTabWithoutOrigin_goesBackToStartTab() {
        val restored = checkNotNull(saver.restore(save(fresh(Chat))))

        Navigator(restored).goBack()

        assertThat(restored.backStack).containsExactly(Home)
    }

    @Test
    fun savedProductState_ignoresFreshLoginAndKeepsInactiveTabAfterSwitching() {
        val restored = saver.restore(save(onSecondTopLevel())) ?: fresh(Login)
        val navigator = Navigator(restored)

        assertThat(restored.isPreStart).isFalse()
        navigator.navigate(Home)

        assertThat(restored.backStack).containsExactly(Home, Detail("home")).inOrder()
        assertThat(restored.subStacks.getValue(ProductTab::class))
            .containsExactly(ProductTab(NavigationRequest("saved")), Detail("tab")).inOrder()
        navigator.navigate(ProductTab())
        assertThat(restored.backStack)
            .containsExactly(Home, Detail("home"), ProductTab(NavigationRequest("saved")), Detail("tab")).inOrder()
    }

    @Test
    fun savedLoginState_remainsPreStartEvenWithFreshProductStart() {
        val restored = saver.restore(save(fresh(Login))) ?: fresh(Home)

        assertThat(restored.isPreStart).isTrue()
        assertThat(restored.backStack).containsExactly(Login)
        assertThat(restored.topLevelStack).isEmpty()
        restored.subStacks.values.forEach { assertThat(it).isEmpty() }
    }

    @Test
    fun unreadableSavedState_fallsBackToFreshSelectedProductTab() {
        val saved = save(onSecondTopLevel()).replace(Detail::class.java.name, "com.untangle.removed.Detail")
        val restored = saver.restore(saved) ?: fresh(ProductTab())

        assertThat(restored.isPreStart).isFalse()
        assertThat(restored.preStartStack).isEmpty()
        assertThat(restored.topLevelStack).containsExactly(Home, ProductTab()).inOrder()
        assertThat(restored.backStack).containsExactly(Home, ProductTab()).inOrder()
        assertThat(restored.subStacks.getValue(Home::class)).containsExactly(Home)
        assertThat(restored.subStacks.getValue(ProductTab::class)).containsExactly(ProductTab())
    }

    @Test
    fun unreadableSavedState_fallsBackToFreshLoginWithoutProductStacks() {
        val restored = saver.restore("invalid json") ?: fresh(Login)

        assertThat(restored.isPreStart).isTrue()
        assertThat(restored.backStack).containsExactly(Login)
        assertThat(restored.topLevelStack).isEmpty()
        restored.subStacks.values.forEach { assertThat(it).isEmpty() }
    }

    @Test
    fun savedKeyWhoseClassIsGone_restoresNothing() {
        val saved = save(onSecondTopLevel()).replace(Detail::class.java.name, "com.untangle.removed.Detail")

        assertThat(saver.restore(saved)).isNull()
    }

    @Test
    fun savedWithAnotherTopLevelCount_restoresNothing() {
        val olderSaver = navigationStateSaver(listOf(Home, ProductTab()), emptySet(), setOf(Login::class))
        val olderState = NavigationState(
            preStartStack = NavBackStack(),
            topLevelStack = NavBackStack(Home),
            subStacks = mapOf(Home::class to NavBackStack(Home), ProductTab::class to NavBackStack(ProductTab())),
            topLevelRoots = listOf(Home, ProductTab()),
            backToOriginKeys = emptySet(),
            preStartKeys = setOf(Login::class),
        )

        assertThat(saver.restore(with(olderSaver) { SaverScope { true }.save(olderState) } as String)).isNull()
    }

    @Test
    fun savedWithAnotherTopLevelRoot_restoresNothing() {
        val otherSaver = navigationStateSaver(listOf(Home, Chat, Detail("tab")), emptySet(), setOf(Login::class))

        assertThat(otherSaver.restore(save(onSecondTopLevel()))).isNull()
    }

    @Test
    fun savedValueOfAnotherShape_restoresNothing() {
        assertThat(saver.restore(listOf("not", "a", "navigation state"))).isNull()
    }

    private fun save(state: NavigationState): String = with(saver) { SaverScope { true }.save(state) } as String

    private fun fresh(initialKey: NavKey) = NavigationState(
        preStartStack = NavBackStack(),
        topLevelStack = NavBackStack(),
        subStacks = mapOf(Home::class to NavBackStack(), Chat::class to NavBackStack(), ProductTab::class to NavBackStack()),
        topLevelRoots = listOf(Home, Chat, ProductTab()),
        backToOriginKeys = setOf(Chat::class),
        preStartKeys = setOf(Login::class),
    ).also { Navigator(it).replaceAll(initialKey) }

    private fun onSecondTopLevel() = fresh(Home).also { state ->
        Navigator(state).apply {
            navigate(Detail("home"))
            navigate(ProductTab(NavigationRequest("saved")))
            navigate(Detail("tab"))
        }
    }
}

// 저장값은 반사로 serializer를 찾으므로 private 키는 읽지 못한다.
@Serializable
internal data object Login : NavKey

@Serializable
internal data object Home : NavKey

@Serializable
internal data class ProductTab(override val request: NavigationRequest? = null) : RequestKey

@Serializable
internal data class NavigationRequest(override val id: String) : NavRequest

@Serializable
internal data class Detail(val id: String) : NavKey

@Serializable
internal data object Chat : NavKey
