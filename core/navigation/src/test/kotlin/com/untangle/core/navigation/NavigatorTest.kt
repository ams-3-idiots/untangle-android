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
import com.untangle.core.navigation.request.NavRequest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test
import kotlin.reflect.KClass

class NavigatorTest {

    private data object Home : NavKey
    private data class TopLevel(override val request: NavRequest? = null) : RequestKey
    private data class Request(override val id: String) : NavRequest
    private data object Screen : NavKey
    private data object Timer : NavKey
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
    fun goBack_withOverlayOpen_closesOnlyTheOverlay() {
        val navigator = navigatorOnTopLevel()
        navigator.navigate(Overlay())

        navigator.goBack()

        assertThat(navigator.state.overlay).isNull()
        assertThat(navigator.state.backStack).containsExactly(Home, TopLevel()).inOrder()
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
    fun navigateToOverlay_opensOverlayAndLeavesTheStacks() {
        val navigator = navigatorOnTopLevel()
        navigator.navigate(Screen)
        val overlay = Overlay("fab")

        navigator.navigate(overlay)

        assertThat(navigator.state.overlay).isEqualTo(overlay)
        assertThat(navigator.state.backStack).containsExactly(Home, TopLevel(), Screen).inOrder()
    }

    @Test
    fun navigateToNonOverlayKey_withOverlayOpen_closesOverlay() {
        val navigator = navigator()
        navigator.navigate(Overlay())

        navigator.navigate(TopLevel())

        assertThat(navigator.state.overlay).isNull()
    }

    @Test
    fun preStartStack_isTheOnlyThingDrawnAndNotAProductScreen() {
        val navigator = navigator(preStart = listOf(Splash), home = emptyList(), topLevel = emptyList())

        assertThat(navigator.state.isPreStart).isTrue()
        assertThat(navigator.state.backStack).containsExactly(Splash)
    }

    @Test
    fun removePreStartRoutes_emptiesPreStartStackAndFillsTopLevelRoots() {
        val navigator = navigator(preStart = listOf(Splash), home = emptyList(), topLevel = emptyList())
        navigator.navigate(Overlay())

        navigator.removePreStartRoutes()

        assertThat(navigator.state.isPreStart).isFalse()
        assertThat(navigator.state.overlay).isNull()
        assertThat(navigator.state.preStartStack).isEmpty()
        assertThat(navigator.subStack(Home::class)).containsExactly(Home)
        assertThat(navigator.subStack(TopLevel::class)).containsExactly(TopLevel())
        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun replaceAll_withPreStartKey_emptiesTopLevelStacksAndClosesOverlay() {
        val navigator = navigator(home = listOf(Home, Screen), topLevel = listOf(TopLevel(Request("a")), Timer))
        navigator.navigate(TopLevel())
        navigator.navigate(Overlay())

        navigator.replaceAll(Login)

        assertThat(navigator.state.preStartStack).containsExactly(Login)
        assertThat(navigator.subStack(Home::class)).isEmpty()
        assertThat(navigator.subStack(TopLevel::class)).isEmpty()
        assertThat(navigator.state.topLevelStack).isEmpty()
        assertThat(navigator.state.overlay).isNull()
        navigator.removePreStartRoutes()
        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun replaceAll_withProductKey_leavesTopLevelRootsAndThatKey() {
        val navigator = navigator(preStart = listOf(Login), home = emptyList(), topLevel = emptyList())

        navigator.replaceAll(Screen)

        assertThat(navigator.state.isPreStart).isFalse()
        assertThat(navigator.subStack(Home::class)).containsExactly(Home, Screen).inOrder()
        assertThat(navigator.subStack(TopLevel::class)).containsExactly(TopLevel())
    }

    private fun navigator(
        preStart: List<NavKey> = emptyList(),
        home: List<NavKey> = listOf(Home),
        topLevel: List<NavKey> = listOf(TopLevel()),
    ) = Navigator(
        NavigationState(
            preStartStack = NavBackStack(*preStart.toTypedArray()),
            topLevelStack = if (preStart.isEmpty()) NavBackStack(Home) else NavBackStack(),
            subStacks = mapOf(
                Home::class to NavBackStack(*home.toTypedArray()),
                TopLevel::class to NavBackStack(*topLevel.toTypedArray()),
            ),
            overlayState = mutableStateOf(null),
            topLevelRoots = listOf(Home, TopLevel()),
            overlayKeys = setOf(Overlay::class),
            preStartKeys = setOf(Splash::class, Login::class),
        ),
    )

    private fun navigatorOnTopLevel() = navigator().also { it.navigate(TopLevel()) }

    private fun Navigator.subStack(key: KClass<out NavKey>) = state.subStacks.getValue(key)
}
