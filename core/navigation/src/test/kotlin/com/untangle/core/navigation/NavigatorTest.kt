package com.untangle.core.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.request.RequestKey
import com.untangle.core.navigation.request.NavRequest
import org.junit.Test
import kotlin.reflect.KClass

class NavigatorTest {

    private data object Home : NavKey
    private data class TopLevel(override val request: NavRequest? = null) : RequestKey
    private data class Request(override val id: String) : NavRequest
    private data object Screen : NavKey
    private data object Timer : NavKey
    private data class Chat(override val request: NavRequest? = null) : RequestKey
    private data object Splash : NavKey
    private data object Login : NavKey

    @Test
    fun screenOnStartTopLevel_isStillThereAfterVisitingTheOtherTopLevel() {
        val navigator = navigator()
        navigator.navigate(Screen)

        navigator.navigate(TopLevel())
        assertThat(navigator.state.backStack).containsExactly(Home, Screen, TopLevel()).inOrder()
        navigator.navigate(Home)

        assertThat(navigator.state.backStack).containsExactly(Home, Screen).inOrder()
    }

    @Test
    fun screenOpenedOnTopLevel_stacksOnThatTopLevelOnly() {
        val navigator = navigatorOnTopLevel()

        navigator.navigate(Screen)

        assertThat(navigator.subStack(Home::class)).containsExactly(Home)
        assertThat(navigator.subStack(TopLevel::class)).containsExactly(TopLevel(), Screen).inOrder()
        assertThat(navigator.state.backStack).containsExactly(Home, TopLevel(), Screen).inOrder()
    }

    @Test
    fun goBack_fromTopLevelRoot_switchesToStartTopLevelAndKeepsItsStack() {
        val navigator = navigator(home = listOf(Home, Screen))
        navigator.navigate(TopLevel())

        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(Home, Screen).inOrder()
        assertThat(navigator.subStack(TopLevel::class)).containsExactly(TopLevel())
    }

    @Test
    fun goBack_fromStartTopLevelRoot_changesNothing() {
        val navigator = navigator()

        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun goBack_fromBackToOriginRoot_returnsToTheTabItWasEnteredFrom() {
        val navigator = navigatorOnTopLevel()
        navigator.navigate(Chat())
        assertThat(navigator.state.backStack).containsExactly(Home, TopLevel(), Chat()).inOrder()

        navigator.goBack()

        assertThat(navigator.state.topLevelStack).containsExactly(Home, TopLevel()).inOrder()
        assertThat(navigator.state.backStack).containsExactly(Home, TopLevel()).inOrder()
    }

    @Test
    fun goBack_fromBackToOriginRoot_enteredFromStartTab_returnsToStartTab() {
        val navigator = navigator()
        navigator.navigate(Chat())

        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun goBack_fromBackToOriginRoot_startedThere_returnsToStartTab() {
        val navigator = navigator(preStart = listOf(Login), home = emptyList(), topLevel = emptyList(), chat = emptyList())
        navigator.replaceAll(Chat())

        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun backToOriginTab_withRequest_keepsTheTabItWasEnteredFrom() {
        val navigator = navigatorOnTopLevel()
        navigator.navigate(Chat())
        val target = Chat(Request("a"))

        navigator.navigate(target)
        assertThat(navigator.subStack(Chat::class)).containsExactly(target)
        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(Home, TopLevel()).inOrder()
    }

    @Test
    fun goBack_fromOtherTopLevelRoot_enteredFromBackToOriginTab_stillReturnsToStartTab() {
        val navigator = navigator()
        navigator.navigate(Chat())
        navigator.navigate(TopLevel())
        assertThat(navigator.state.topLevelStack).containsExactly(Home, TopLevel()).inOrder()

        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun navigateToCurrentTopLevel_withoutRequest_leavesItsStackAndRequest() {
        val target = TopLevel(Request("a"))
        val navigator = navigator(topLevel = listOf(target, Screen))
        navigator.navigate(TopLevel())

        navigator.navigate(TopLevel())

        assertThat(navigator.subStack(TopLevel::class)).containsExactly(target, Screen).inOrder()
    }

    @Test
    fun navigateToTopLevel_withRequest_replacesOnlyThatTopLevelsStack() {
        val navigator = navigator(home = listOf(Home, Screen), topLevel = listOf(TopLevel(), Timer))
        val target = TopLevel(Request("a"))

        navigator.navigate(target)

        assertThat(navigator.subStack(TopLevel::class)).containsExactly(target)
        assertThat(navigator.subStack(Home::class)).containsExactly(Home, Screen).inOrder()
        assertThat(navigator.state.backStack).containsExactly(Home, Screen, target).inOrder()
        assertThat(navigator.state.topLevelStack).containsExactly(Home, TopLevel()).inOrder()
    }

    @Test
    fun screenInAnotherTopLevelsStack_movesToTheCurrentTopLevelsStack() {
        val navigator = navigator(home = listOf(Home, Timer))
        navigator.navigate(TopLevel())

        navigator.navigate(Timer)

        assertThat(navigator.subStack(Home::class)).containsExactly(Home)
        assertThat(navigator.subStack(TopLevel::class)).containsExactly(TopLevel(), Timer).inOrder()
        assertThat(navigator.state.backStack).containsNoDuplicates()
    }

    @Test
    fun preStartStack_isTheOnlyThingDrawnAndNotAProductScreen() {
        val navigator = navigator(preStart = listOf(Splash), home = emptyList(), topLevel = emptyList(), chat = emptyList())

        assertThat(navigator.state.isPreStart).isTrue()
        assertThat(navigator.state.backStack).containsExactly(Splash)
    }

    @Test
    fun removePreStartRoutes_emptiesPreStartStackAndFillsTopLevelRoots() {
        val navigator = navigator(preStart = listOf(Splash), home = emptyList(), topLevel = emptyList(), chat = emptyList())

        navigator.removePreStartRoutes()

        assertThat(navigator.state.isPreStart).isFalse()
        assertThat(navigator.state.preStartStack).isEmpty()
        assertThat(navigator.subStack(Home::class)).containsExactly(Home)
        assertThat(navigator.subStack(TopLevel::class)).containsExactly(TopLevel())
        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun replaceAll_withPreStartKey_emptiesTopLevelStacks() {
        val navigator = navigator(home = listOf(Home, Screen), topLevel = listOf(TopLevel(Request("a")), Timer))
        navigator.navigate(TopLevel())
        navigator.navigate(Chat())

        navigator.replaceAll(Login)

        assertThat(navigator.state.preStartStack).containsExactly(Login)
        assertThat(navigator.subStack(Home::class)).isEmpty()
        assertThat(navigator.subStack(TopLevel::class)).isEmpty()
        assertThat(navigator.subStack(Chat::class)).isEmpty()
        assertThat(navigator.state.topLevelStack).isEmpty()
        navigator.removePreStartRoutes()
        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun replaceAll_withProductKey_leavesTopLevelRootsAndThatKey() {
        val navigator = navigator(preStart = listOf(Login), home = emptyList(), topLevel = emptyList(), chat = emptyList())

        navigator.replaceAll(Screen)

        assertThat(navigator.state.isPreStart).isFalse()
        assertThat(navigator.subStack(Home::class)).containsExactly(Home, Screen).inOrder()
        assertThat(navigator.subStack(TopLevel::class)).containsExactly(TopLevel())
    }

    private fun navigator(
        preStart: List<NavKey> = emptyList(),
        home: List<NavKey> = listOf(Home),
        topLevel: List<NavKey> = listOf(TopLevel()),
        chat: List<NavKey> = listOf(Chat()),
    ) = Navigator(
        NavigationState(
            preStartStack = NavBackStack(*preStart.toTypedArray()),
            topLevelStack = if (preStart.isEmpty()) NavBackStack(Home) else NavBackStack(),
            subStacks = mapOf(
                Home::class to NavBackStack(*home.toTypedArray()),
                TopLevel::class to NavBackStack(*topLevel.toTypedArray()),
                Chat::class to NavBackStack(*chat.toTypedArray()),
            ),
            topLevelRoots = listOf(Home, Chat(), TopLevel()),
            backToOriginKeys = setOf(Chat::class),
            preStartKeys = setOf(Splash::class, Login::class),
        ),
    )

    private fun navigatorOnTopLevel() = navigator().also { it.navigate(TopLevel()) }

    private fun Navigator.subStack(key: KClass<out NavKey>) = state.subStacks.getValue(key)
}
