package com.untangle.core.navigation

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.serialization.NavBackStackSerializer
import androidx.navigation3.runtime.serialization.NavKeySerializer
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.Source
import com.untangle.core.navigation.key.ChatRoute
import com.untangle.core.navigation.key.NoticeDetailRoute
import com.untangle.core.navigation.key.NoticeRoute
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.TodoRoute
import com.untangle.core.navigation.request.PlanRequest
import com.untangle.core.navigation.request.RequestKey
import com.untangle.core.navigation.request.TabRequest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

class NavigatorTest {

    private data object Home : NavKey
    private data class Tab(override val request: TabRequest? = null) : RequestKey
    private data class Request(override val id: String) : TabRequest
    private data object Screen : NavKey
    private data object Timer : NavKey
    private data class Overlay(val id: String = "") : NavKey
    private data object Splash : NavKey
    private data object Login : NavKey

    @Test
    fun restoredNoticeDetail_isRemovedFromEveryStack_andBackReturnsToTheList() {
        val serializer = NavBackStackSerializer(elementSerializer = NavKeySerializer<NavKey>())
        val restored = Json.decodeFromString(
            serializer,
            """[
                {"type":"com.untangle.core.navigation.key.TodoRoute","value":{}},
                {"type":"com.untangle.core.navigation.key.NoticeRoute","value":{}},
                {"type":"com.untangle.core.navigation.key.NoticeDetailRoute","value":{"noticeId":"notice-1"}}
            ]""",
        )

        val navigator = navigator(
            home = restored,
            tab = listOf(PlanRoute(), NoticeRoute, NoticeDetailRoute(noticeId = "removed")),
        )

        assertThat(navigator.state.stacks[1]).containsExactly(TodoRoute, NoticeRoute).inOrder()
        assertThat(navigator.state.stacks[2]).containsExactly(PlanRoute(), NoticeRoute).inOrder()
        navigator.goBack()
        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
    }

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
    fun screenOnStartTab_isStillThereAfterVisitingTheOtherTab() {
        val navigator = navigator()
        navigator.navigate(Screen)

        navigator.navigate(Tab())
        assertThat(navigator.state.backStack).containsExactly(Home, Screen, Tab()).inOrder()
        navigator.navigate(Home)

        assertThat(navigator.state.backStack).containsExactly(Home, Screen).inOrder()
    }

    @Test
    fun screenOpenedOnTab_stacksOnThatTabOnly() {
        val navigator = navigatorOnTab()

        navigator.navigate(Screen)

        assertThat(navigator.state.stacks[1]).containsExactly(Home)
        assertThat(navigator.state.stacks[2]).containsExactly(Tab(), Screen).inOrder()
        assertThat(navigator.state.backStack).containsExactly(Home, Tab(), Screen).inOrder()
    }

    @Test
    fun goBack_fromTabRoot_switchesToStartTabAndKeepsItsStack() {
        val navigator = navigator(home = listOf(Home, Screen))
        navigator.navigate(Tab())

        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(Home, Screen).inOrder()
        assertThat(navigator.state.stacks[2]).containsExactly(Tab())
    }

    @Test
    fun goBack_fromStartTabRoot_changesNothing() {
        val navigator = navigator()

        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun goBack_withOverlayOpen_closesOnlyTheOverlay() {
        val navigator = navigatorOnTab()
        navigator.navigate(Overlay())

        navigator.goBack()

        assertThat(navigator.state.overlay).isNull()
        assertThat(navigator.state.backStack).containsExactly(Home, Tab()).inOrder()
    }

    @Test
    fun navigateToCurrentTab_withoutRequest_leavesItsStackAndRequest() {
        val target = Tab(Request("a"))
        val navigator = navigator(tab = listOf(target, Screen))
        navigator.navigate(Tab())

        navigator.navigate(Tab())

        assertThat(navigator.state.stacks[2]).containsExactly(target, Screen).inOrder()
    }

    @Test
    fun navigateToTab_withRequest_replacesOnlyThatTabsStack() {
        val navigator = navigator(home = listOf(Home, Screen), tab = listOf(Tab(), Timer))
        val target = Tab(Request("a"))

        navigator.navigate(target)

        assertThat(navigator.state.stacks[2]).containsExactly(target)
        assertThat(navigator.state.stacks[1]).containsExactly(Home, Screen).inOrder()
        assertThat(navigator.state.backStack).containsExactly(Home, Screen, target).inOrder()
    }

    @Test
    fun screenInAnotherTabsStack_movesToTheCurrentTabsStack() {
        val navigator = navigator(home = listOf(Home, Timer))
        navigator.navigate(Tab())

        navigator.navigate(Timer)

        assertThat(navigator.state.stacks[1]).containsExactly(Home)
        assertThat(navigator.state.stacks[2]).containsExactly(Tab(), Timer).inOrder()
        assertThat(navigator.state.backStack).containsNoDuplicates()
    }

    @Test
    fun navigateToOverlay_opensOverlayAndLeavesTheStacks() {
        val navigator = navigatorOnTab()
        navigator.navigate(Screen)
        val overlay = Overlay("fab")

        navigator.navigate(overlay)

        assertThat(navigator.state.overlay).isEqualTo(overlay)
        assertThat(navigator.state.backStack).containsExactly(Home, Tab(), Screen).inOrder()
    }

    @Test
    fun navigateToNonOverlayKey_withOverlayOpen_closesOverlay() {
        val navigator = navigator()
        navigator.navigate(Overlay())

        navigator.navigate(Tab())

        assertThat(navigator.state.overlay).isNull()
    }

    @Test
    fun preStartStack_isTheOnlyThingDrawnAndNotAProductScreen() {
        val navigator = navigator(preStart = listOf(Splash), home = emptyList(), tab = emptyList())

        assertThat(navigator.state.isPreStart).isTrue()
        assertThat(navigator.state.backStack).containsExactly(Splash)
    }

    @Test
    fun removePreStartRoutes_emptiesPreStartStackAndFillsTabRoots() {
        val navigator = navigator(preStart = listOf(Splash), home = emptyList(), tab = emptyList())
        navigator.navigate(Overlay())

        navigator.removePreStartRoutes()

        assertThat(navigator.state.isPreStart).isFalse()
        assertThat(navigator.state.overlay).isNull()
        assertThat(navigator.state.stacks.map { it.toList() }).containsExactly(emptyList<NavKey>(), listOf(Home), listOf(Tab())).inOrder()
        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun replaceAll_withPreStartKey_emptiesTabStacksAndClosesOverlay() {
        val navigator = navigator(home = listOf(Home, Screen), tab = listOf(Tab(Request("a")), Timer))
        navigator.navigate(Tab())
        navigator.navigate(Overlay())

        navigator.replaceAll(Login)

        assertThat(navigator.state.stacks.map { it.toList() }).containsExactly(listOf(Login), emptyList<NavKey>(), emptyList<NavKey>()).inOrder()
        assertThat(navigator.state.overlay).isNull()
        navigator.removePreStartRoutes()
        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun replaceAll_withProductKey_leavesTabRootsAndThatKey() {
        val navigator = navigator(preStart = listOf(Login), home = emptyList(), tab = emptyList())

        navigator.replaceAll(Screen)

        assertThat(navigator.state.isPreStart).isFalse()
        assertThat(navigator.state.stacks[1]).containsExactly(Home, Screen).inOrder()
        assertThat(navigator.state.stacks[2]).containsExactly(Tab())
    }

    private fun navigator(
        preStart: List<NavKey> = emptyList(),
        home: List<NavKey> = listOf(Home),
        tab: List<NavKey> = listOf(Tab()),
    ) = Navigator(
        NavigationState(
            preStartStack = NavBackStack(*preStart.toTypedArray()),
            tabStacks = listOf(NavBackStack(*home.toTypedArray()), NavBackStack(*tab.toTypedArray())),
            currentTabState = mutableIntStateOf(0),
            overlayState = mutableStateOf(null),
            tabRoots = listOf(Home, Tab()),
            overlayKeys = setOf(Overlay::class),
            preStartKeys = setOf(Splash::class, Login::class),
        ),
    )

    private fun navigatorOnTab() = navigator().also { it.navigate(Tab()) }
}
