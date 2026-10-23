package com.untangle.core.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.request.NavRequest
import com.untangle.core.navigation.request.RequestKey
import org.junit.Test

class NavigationStateTest {

    private data object Key : NavKey
    private data object Login : NavKey
    private data object Home : NavKey
    private data object Chat : NavKey
    private data class ProductTab(override val request: NavigationRequest? = null) : RequestKey
    private data class NavigationRequest(override val id: String) : NavRequest
    private data class Detail(val id: String) : NavKey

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
    fun emptyState_startsAtInitialKey() {
        val state = state().also { it.startAt(ProductTab()) }

        assertThat(state.topLevelStack).containsExactly(Home, ProductTab()).inOrder()
        assertThat(state.backStack).containsExactly(Home, ProductTab()).inOrder()
        assertThat(state.subStacks.getValue(Chat::class)).containsExactly(Chat)
    }

    @Test
    fun restoredProductState_ignoresInitialLoginAndKeepsEveryTab() {
        val state = state(
            topLevel = listOf(Home, ProductTab()),
            home = listOf(Home, Detail("home")),
            product = listOf(ProductTab(NavigationRequest("saved")), Detail("tab")),
        ).also { it.startAt(Login) }

        assertThat(state.isPreStart).isFalse()
        assertThat(state.backStack)
            .containsExactly(Home, Detail("home"), ProductTab(NavigationRequest("saved")), Detail("tab")).inOrder()
    }

    @Test
    fun restoredLoginState_ignoresInitialProduct() {
        val state = state(preStart = listOf(Login)).also { it.startAt(Home) }

        assertThat(state.isPreStart).isTrue()
        assertThat(state.backStack).containsExactly(Login)
        state.subStacks.values.forEach { assertThat(it).isEmpty() }
    }

    @Test
    fun restoredBackToOriginTab_goesBackToTheTabItWasEnteredFrom() {
        val state = state(topLevel = listOf(Home, ProductTab(), Chat), product = listOf(ProductTab(), Detail("tab")))
            .also { it.startAt(Home) }

        Navigator(state).goBack()

        assertThat(state.backStack).containsExactly(Home, ProductTab(), Detail("tab")).inOrder()
    }

    private fun state(
        preStart: List<NavKey> = emptyList(),
        topLevel: List<NavKey> = emptyList(),
        home: List<NavKey> = if (topLevel.isEmpty()) emptyList() else listOf(Home),
        product: List<NavKey> = if (topLevel.isEmpty()) emptyList() else listOf(ProductTab()),
    ) = NavigationState(
        preStartStack = NavBackStack(*preStart.toTypedArray()),
        topLevelStack = NavBackStack(*topLevel.toTypedArray()),
        subStacks = mapOf(
            Home::class to NavBackStack(*home.toTypedArray()),
            Chat::class to if (topLevel.isEmpty()) NavBackStack() else NavBackStack(Chat),
            ProductTab::class to NavBackStack(*product.toTypedArray()),
        ),
        topLevelRoots = listOf(Home, Chat, ProductTab()),
        backToOriginKeys = setOf(Chat::class),
        preStartKeys = setOf(Login::class),
    )
}
