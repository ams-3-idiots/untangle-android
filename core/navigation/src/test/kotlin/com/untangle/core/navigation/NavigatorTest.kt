package com.untangle.core.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.serialization.NavBackStackSerializer
import androidx.navigation3.runtime.serialization.NavKeySerializer
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.Source
import com.untangle.core.navigation.key.ChatRoute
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
    private data class Overlay(val id: String = "") : NavKey
    private data object Splash : NavKey
    private data object Login : NavKey

    @Test
    fun restoredNoticeDetail_returnsToItsListAndOriginalTab() {
        val serializer = NavBackStackSerializer(elementSerializer = NavKeySerializer<NavKey>())
        val restored = Json.decodeFromString(
            serializer,
            """[
                {"type":"com.untangle.core.navigation.key.TodoRoute","value":{}},
                {"type":"com.untangle.core.navigation.key.PlanRoute","value":{}},
                {"type":"com.untangle.core.navigation.key.NoticeRoute","value":{}},
                {"type":"com.untangle.core.navigation.key.NoticeDetailRoute","value":{"noticeId":"notice-1"}}
            ]""",
        )

        val navigator = navigatorWith(restored)

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute(), NoticeRoute).inOrder()
        navigator.goBack()
        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
    }

    @Test
    fun restoredNoticeDetail_fromTodo_returnsToTodoInOneBack() {
        val serializer = NavBackStackSerializer(elementSerializer = NavKeySerializer<NavKey>())
        val restored = Json.decodeFromString(
            serializer,
            """[
                {"type":"com.untangle.core.navigation.key.TodoRoute","value":{}},
                {"type":"com.untangle.core.navigation.key.NoticeRoute","value":{}},
                {"type":"com.untangle.core.navigation.key.NoticeDetailRoute","value":{"noticeId":"removed"}}
            ]""",
        )

        val navigator = navigatorWith(restored)

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, NoticeRoute).inOrder()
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
    fun navigateToTab_fromHome_pushesOnTopOfHome() {
        val navigator = navigator()

        navigator.navigate(Tab())

        assertThat(navigator.state.backStack).containsExactly(Home, Tab()).inOrder()
    }

    @Test
    fun navigateToTab_whenOnTab_keepsSingleEntry() {
        val navigator = navigatorOnTab()

        navigator.navigate(Tab())

        assertThat(navigator.state.backStack).containsExactly(Home, Tab()).inOrder()
    }

    @Test
    fun navigateToHome_fromTab_popsBackToHome() {
        val navigator = navigatorOnTab()

        navigator.navigate(Home)

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun goBack_fromTab_returnsToHome() {
        val navigator = navigatorOnTab()

        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun navigateToOverlay_fromTab_opensOverlayAndKeepsBackStack() {
        val navigator = navigatorOnTab()
        val overlay = Overlay("fab")

        navigator.navigate(overlay)

        assertThat(navigator.state.backStack).containsExactly(Home, Tab()).inOrder()
        assertThat(navigator.state.overlay).isEqualTo(overlay)
    }

    @Test
    fun navigateToTab_fromScreen_keepsScreenAndClosesOverlay() {
        val navigator = navigatorOnTab()
        navigator.navigate(Screen)
        navigator.navigate(Overlay())

        navigator.navigate(Tab())

        assertThat(navigator.state.backStack).containsExactly(Home, Screen, Tab()).inOrder()
        assertThat(navigator.state.overlay).isNull()
    }

    @Test
    fun replaceAll_withPreStartKey_leavesOnlyItAndClosesOverlay() {
        val navigator = navigatorOnTab()
        navigator.navigate(Screen)
        navigator.navigate(Overlay())

        navigator.replaceAll(Login)

        assertThat(navigator.state.backStack).containsExactly(Login)
        assertThat(navigator.state.overlay).isNull()
    }

    @Test
    fun replaceAll_withHome_leavesOnlyHome() {
        val navigator = navigatorWithBackStack(Splash, Login, Tab())

        navigator.replaceAll(Home)

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun removePreStartRoutes_removesAllPreStartEntriesAndClosesOverlay() {
        val navigator = navigatorWithBackStack(Splash, Home, Login, Screen, Splash, Tab())
        navigator.navigate(Overlay())

        navigator.removePreStartRoutes()

        assertThat(navigator.state.backStack).containsExactly(Home, Screen, Tab()).inOrder()
        assertThat(navigator.state.overlay).isNull()
    }

    @Test
    fun removePreStartRoutes_whenOnlyPreStartRoutesRemain_addsStartKey() {
        val navigator = navigatorWithBackStack(Splash, Login)

        navigator.removePreStartRoutes()

        assertThat(navigator.state.backStack).containsExactly(Home)
    }

    @Test
    fun navigateToTab_withoutRequest_keepsTheStackedKeysRequest() {
        val navigator = navigator()
        val target = Tab(Request("a"))
        navigator.navigate(target)
        navigator.navigate(Screen)

        navigator.navigate(Tab())

        assertThat(navigator.state.backStack.last()).isEqualTo(target)
    }

    @Test
    fun sameTab_staysSingleInTheBackStack() {
        val navigator = navigator()
        navigator.navigate(Tab(Request("a")))
        val second = Tab(Request("b"))
        navigator.navigate(second)

        navigator.navigate(Tab())

        assertThat(navigator.state.backStack.filterIsInstance<Tab>()).containsExactly(second)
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
        val navigator = navigatorOnTab()
        navigator.navigate(Screen)

        navigator.navigate(Overlay())

        assertThat(navigator.state.backStack).containsExactly(Home, Tab(), Screen).inOrder()
    }

    private fun navigatorWith(backStack: NavBackStack<NavKey>) = Navigator(
        NavigationState(
            mutableBackStack = backStack,
            overlayState = mutableStateOf(null),
            startKey = Home,
            tabKeys = setOf(Home::class, Tab::class),
            overlayKeys = setOf(Overlay::class),
            preStartKeys = setOf(Splash::class, Login::class),
        ),
    )

    private fun navigatorWithBackStack(vararg keys: NavKey) = navigatorWith(NavBackStack(*keys))

    private fun navigator() = navigatorWithBackStack(Home)

    private fun navigatorOnTab() = navigator().also { it.navigate(Tab()) }
}
