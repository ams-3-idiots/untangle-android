package com.untangle.core.navigation

import androidx.compose.runtime.mutableStateOf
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
        topLevelRoots = listOf(Home, ProductTab()),
        overlayKeys = setOf(Overlay::class),
        preStartKeys = setOf(Login::class),
    )

    @Test
    fun freshProductStart_fillsEveryRootWithoutPreStartRoutes() {
        val state = fresh(Home)

        assertThat(state.isPreStart).isFalse()
        assertThat(state.preStartStack).isEmpty()
        assertThat(state.topLevelStack).containsExactly(Home)
        assertThat(state.backStack).containsExactly(Home)
        assertThat(state.subStacks.mapValues { it.value.toList() }).isEqualTo(
            mapOf(Home::class to listOf(Home), ProductTab::class to listOf(ProductTab())),
        )
        assertThat(state.overlay).isNull()
    }

    @Test
    fun freshSelectedProductTab_keepsStartRootBeforeSelectedRootAndPreservesRequest() {
        val selected = ProductTab(NavigationRequest("initial"))
        val state = fresh(selected)

        assertThat(state.isPreStart).isFalse()
        assertThat(state.preStartStack).isEmpty()
        assertThat(state.topLevelStack).containsExactly(Home, ProductTab()).inOrder()
        assertThat(state.backStack).containsExactly(Home, selected).inOrder()
        assertThat(state.subStacks.getValue(Home::class)).containsExactly(Home)
        assertThat(state.subStacks.getValue(ProductTab::class)).containsExactly(selected)

        Navigator(state).goBack()

        assertThat(state.backStack).containsExactly(Home)
        assertThat(state.subStacks.getValue(ProductTab::class)).containsExactly(selected)
    }

    @Test
    fun freshLoginStart_keepsProductStacksEmptyUntilLeavingPreStart() {
        val state = fresh(Login)

        assertThat(state.isPreStart).isTrue()
        assertThat(state.preStartStack).containsExactly(Login)
        assertThat(state.backStack).containsExactly(Login)
        assertThat(state.topLevelStack).isEmpty()
        state.subStacks.values.forEach { assertThat(it).isEmpty() }
        assertThat(state.overlay).isNull()

        Navigator(state).removePreStartRoutes()

        assertThat(state.isPreStart).isFalse()
        assertThat(state.backStack).containsExactly(Home)
        assertThat(state.subStacks.getValue(Home::class)).containsExactly(Home)
        assertThat(state.subStacks.getValue(ProductTab::class)).containsExactly(ProductTab())
    }

    @Test(expected = IllegalArgumentException::class)
    fun freshOverlayStart_isRejected() {
        fresh(Overlay)
    }

    @Test(expected = IllegalArgumentException::class)
    fun freshDetailStart_isRejected() {
        fresh(Detail("initial"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun freshStartWithoutProductRoots_isRejected() {
        createNavigationState(Login, emptyList(), setOf(Overlay::class), setOf(Login::class))
    }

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

        assertThat(restored?.isPreStart).isFalse()
        assertThat(restored?.preStartStack).isEmpty()
        assertThat(restored?.backStack)
            .containsExactly(Home, Detail("home"), ProductTab(NavigationRequest("saved")), Detail("tab")).inOrder()
        assertThat(restored?.topLevelStack).containsExactly(Home, ProductTab()).inOrder()
        assertThat(restored?.subStacks?.mapValues { it.value.toList() })
            .isEqualTo(
                mapOf(
                    Home::class to listOf(Home, Detail("home")),
                    ProductTab::class to listOf(ProductTab(NavigationRequest("saved")), Detail("tab")),
                ),
            )
        assertThat(restored?.overlay).isEqualTo(Overlay)
    }

    @Test
    fun savedProductState_ignoresFreshLoginAndKeepsInactiveTabAfterSwitching() {
        val restored = saver.restore(save(onSecondTopLevel())) ?: fresh(Login)
        val navigator = Navigator(restored)

        assertThat(restored.isPreStart).isFalse()
        assertThat(restored.overlay).isEqualTo(Overlay)
        navigator.navigate(Home)

        assertThat(restored.backStack).containsExactly(Home, Detail("home")).inOrder()
        assertThat(restored.subStacks.getValue(ProductTab::class))
            .containsExactly(ProductTab(NavigationRequest("saved")), Detail("tab")).inOrder()
        assertThat(restored.overlay).isNull()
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
        assertThat(restored.overlay).isNull()
    }

    @Test
    fun unreadableSavedState_fallsBackToFreshLoginWithoutProductStacksOrOverlay() {
        val restored = saver.restore("invalid json") ?: fresh(Login)

        assertThat(restored.isPreStart).isTrue()
        assertThat(restored.backStack).containsExactly(Login)
        assertThat(restored.topLevelStack).isEmpty()
        restored.subStacks.values.forEach { assertThat(it).isEmpty() }
        assertThat(restored.overlay).isNull()
    }

    @Test
    fun savedKeyWhoseClassIsGone_restoresNothing() {
        val saved = save(onSecondTopLevel()).replace(Detail::class.java.name, "com.untangle.removed.Detail")

        assertThat(saver.restore(saved)).isNull()
    }

    @Test
    fun savedWithAnotherTopLevelCount_restoresNothing() {
        val otherSaver = navigationStateSaver(listOf(Home), setOf(Overlay::class), setOf(Login::class))

        assertThat(otherSaver.restore(save(onSecondTopLevel()))).isNull()
    }

    @Test
    fun savedWithAnotherTopLevelRoot_restoresNothing() {
        val otherSaver = navigationStateSaver(listOf(Home, Overlay), emptySet(), setOf(Login::class))

        assertThat(otherSaver.restore(save(onSecondTopLevel()))).isNull()
    }

    @Test
    fun savedValueOfAnotherShape_restoresNothing() {
        assertThat(saver.restore(listOf("not", "a", "navigation state"))).isNull()
    }

    private fun save(state: NavigationState): String = with(saver) { SaverScope { true }.save(state) } as String

    private fun fresh(initialKey: NavKey) = createNavigationState(
        initialKey = initialKey,
        topLevelRoots = listOf(Home, ProductTab()),
        overlayKeys = setOf(Overlay::class),
        preStartKeys = setOf(Login::class),
    )

    private fun onSecondTopLevel() = fresh(Home).also { state ->
        Navigator(state).apply {
            navigate(Detail("home"))
            navigate(ProductTab(NavigationRequest("saved")))
            navigate(Detail("tab"))
            navigate(Overlay)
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
internal data object Overlay : NavKey
