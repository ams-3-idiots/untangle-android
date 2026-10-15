package com.untangle.core.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.Source
import com.untangle.core.navigation.key.ChatRoute
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.request.PlanRequest
import com.untangle.core.navigation.request.RequestKey
import com.untangle.core.navigation.request.TopLevelRequest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

class NavigatorTest {

    private data object Home : NavKey
    private data class TopLevel(override val request: TopLevelRequest? = null) : RequestKey
    private data class Request(override val id: String) : TopLevelRequest
    private data object Screen : NavKey
    private data class Overlay(val id: String = "") : NavKey
    private data object Splash : NavKey
    private data object Login : NavKey

    @Test
    fun chatEntrySource_survivesSerialization() {
        val route = ChatRoute(itemId = "task", source = "detail_split_more")

        val restored = Json.decodeFromString<ChatRoute>(Json.encodeToString(route))

        assertThat(restored).isEqualTo(route)
    }

    @Test
    fun olderSavedChatRoute_canStillBeRestored() {
        val restored = Json.decodeFromString<ChatRoute>("""{"itemId":"task"}""")

        assertThat(restored.itemId).isEqualTo("task")
        assertThat(restored.source).isEqualTo("unknown")
        assertThat(restored.splitIntro).isFalse()
    }

    @Test
    fun splitIntro_survivesSerialization() {
        val route = ChatRoute(splitIntro = true)

        val restored = Json.decodeFromString<ChatRoute>(Json.encodeToString(route))

        assertThat(restored).isEqualTo(route)
        assertThat(restored.splitIntro).isTrue()
    }

    @Test
    fun planRouteRequest_survivesSerialization_andOlderPlanRouteRestoresWithoutRequest() {
        val route = PlanRoute(PlanRequest.OpenTask(taskId = "task", id = "a"))

        val restored = Json.decodeFromString<PlanRoute>(Json.encodeToString(route))
        val older = Json.decodeFromString(PlanRoute.serializer(), "{}")

        assertThat(restored).isEqualTo(route)
        assertThat(older).isEqualTo(PlanRoute(null))
    }

    @Test
    fun planRequestOrigin_survivesSerialization_andOlderRequestRestoresWithoutIt() {
        val routes = listOf(
            PlanRoute(PlanRequest.OpenTask("t1", "r1", isSample = true, source = Source.Reminder("rid:1"))),
            PlanRoute(PlanRequest.ShowToday("r2", source = Source.Widget(3))),
            PlanRoute(PlanRequest.AddToday("r3")),
            PlanRoute(PlanRequest.ShowDay("2026-10-16", "r4")),
        )

        val restored = routes.map { Json.decodeFromString<PlanRoute>(Json.encodeToString(it)) }
        val older = Json.decodeFromString<PlanRoute>(
            """{"request":{"type":"com.untangle.core.navigation.request.PlanRequest.OpenTask","taskId":"t1","id":"r1"}}""",
        )

        assertThat(restored).isEqualTo(routes)
        assertThat(older).isEqualTo(PlanRoute(PlanRequest.OpenTask("t1", "r1", isSample = false, source = null)))
    }

    @Test
    fun navigateToTopLevel_fromHome_pushesOnTopOfHome() {
        val navigator = navigator()

        navigator.navigate(TopLevel())

        assertThat(navigator.state.backStack).containsExactly(Home, TopLevel()).inOrder()
    }

    @Test
    fun navigateToTopLevel_whenOnTopLevel_keepsSingleEntry() {
        val navigator = navigatorOnTopLevel()

        navigator.navigate(TopLevel())

        assertThat(navigator.state.backStack).containsExactly(Home, TopLevel()).inOrder()
    }

    @Test
    fun navigateToHome_fromTopLevel_popsBackToHome() {
        val navigator = navigatorOnTopLevel()

        navigator.navigate(Home)

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun goBack_fromTopLevel_returnsToHome() {
        val navigator = navigatorOnTopLevel()

        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun navigateToOverlay_fromTopLevel_opensOverlayAndKeepsBackStack() {
        val navigator = navigatorOnTopLevel()
        val overlay = Overlay("fab")

        navigator.navigate(overlay)

        assertThat(navigator.state.backStack).containsExactly(Home, TopLevel()).inOrder()
        assertThat(navigator.state.overlay).isEqualTo(overlay)
    }

    @Test
    fun navigateToTopLevel_fromScreen_keepsScreenAndClosesOverlay() {
        val navigator = navigatorOnTopLevel()
        navigator.navigate(Screen)
        navigator.navigate(Overlay())

        navigator.navigate(TopLevel())

        assertThat(navigator.state.backStack).containsExactly(Home, Screen, TopLevel()).inOrder()
        assertThat(navigator.state.overlay).isNull()
    }

    @Test
    fun replaceAll_withPreStartKey_leavesOnlyItAndClosesOverlay() {
        val navigator = navigatorOnTopLevel()
        navigator.navigate(Screen)
        navigator.navigate(Overlay())

        navigator.replaceAll(Login)

        assertThat(navigator.state.backStack).containsExactly(Login)
        assertThat(navigator.state.overlay).isNull()
    }

    @Test
    fun replaceAll_withHome_leavesOnlyHome() {
        val navigator = navigatorWithBackStack(Splash, Login, TopLevel())

        navigator.replaceAll(Home)

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun removePreStartRoutes_removesAllPreStartEntriesAndClosesOverlay() {
        val navigator = navigatorWithBackStack(Splash, Home, Login, Screen, Splash, TopLevel())
        navigator.navigate(Overlay())

        navigator.removePreStartRoutes()

        assertThat(navigator.state.backStack).containsExactly(Home, Screen, TopLevel()).inOrder()
        assertThat(navigator.state.overlay).isNull()
    }

    @Test
    fun removePreStartRoutes_whenOnlyPreStartRoutesRemain_addsStartKey() {
        val navigator = navigatorWithBackStack(Splash, Login)

        navigator.removePreStartRoutes()

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun navigateToTopLevel_withoutRequest_keepsTheStackedKeysRequest() {
        val navigator = navigator()
        val target = TopLevel(Request("a"))
        navigator.navigate(target)
        navigator.navigate(Screen)

        navigator.navigate(TopLevel())

        assertThat(navigator.state.backStack.last()).isEqualTo(target)
    }

    @Test
    fun sameTopLevel_staysSingleInTheBackStack() {
        val navigator = navigator()
        navigator.navigate(TopLevel(Request("a")))
        val second = TopLevel(Request("b"))
        navigator.navigate(second)

        navigator.navigate(TopLevel())

        assertThat(navigator.state.backStack.filterIsInstance<TopLevel>()).containsExactly(second)
    }

    @Test
    fun navigateToNonOverlayKey_withOverlayOpen_closesOverlay() {
        val navigator = navigator()
        navigator.navigate(Overlay())

        navigator.navigate(Screen)

        assertThat(navigator.state.overlay).isNull()
        assertThat(navigator.state.backStack).containsExactly(Home, Screen).inOrder()
    }

    @Test
    fun navigateToOverlay_leavesTheBackStackUnchanged() {
        val navigator = navigatorOnTopLevel()
        navigator.navigate(Screen)

        navigator.navigate(Overlay())

        assertThat(navigator.state.backStack).containsExactly(Home, TopLevel(), Screen).inOrder()
    }

    private fun navigatorWith(backStack: NavBackStack<NavKey>) = Navigator(
        NavigationState(
            mutableBackStack = backStack,
            overlayState = mutableStateOf(null),
            startKey = Home,
            topLevelKeys = setOf(Home::class, TopLevel::class),
            overlayKeys = setOf(Overlay::class),
            preStartKeys = setOf(Splash::class, Login::class),
        ),
    )

    private fun navigatorWithBackStack(vararg keys: NavKey) = navigatorWith(NavBackStack(*keys))

    private fun navigator() = navigatorWithBackStack(Home)

    private fun navigatorOnTopLevel() = navigator().also { it.navigate(TopLevel()) }
}
