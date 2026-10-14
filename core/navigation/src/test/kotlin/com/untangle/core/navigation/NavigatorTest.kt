package com.untangle.core.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.serialization.NavBackStackSerializer
import androidx.navigation3.runtime.serialization.NavKeySerializer
import com.google.common.truth.Truth.assertThat
import com.untangle.core.deeplink.Source
import com.untangle.core.navigation.key.ChatRoute
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.NoticeRoute
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.SettingsRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import com.untangle.core.navigation.request.PlanRequest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

class NavigatorTest {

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

        val navigator = Navigator(NavigationState(restored, mutableStateOf(null)))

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

        val navigator = Navigator(NavigationState(restored, mutableStateOf(null)))

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, NoticeRoute).inOrder()
        navigator.goBack()
        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
    }

    @Test
    fun chatEntrySource_survivesSerializationAndNavigation() {
        val route = ChatRoute(itemId = "task", source = "detail_split_more")
        val restored = Json.decodeFromString<ChatRoute>(Json.encodeToString(route))
        val navigator = navigator()

        navigator.navigate(restored)

        assertThat(navigator.state.chatOverlay).isEqualTo(route)
        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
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
        )

        val restored = routes.map { Json.decodeFromString<PlanRoute>(Json.encodeToString(it)) }
        val older = Json.decodeFromString<PlanRoute>(
            """{"request":{"type":"com.untangle.core.navigation.request.PlanRequest.OpenTask","taskId":"t1","id":"r1"}}""",
        )

        assertThat(restored).isEqualTo(routes)
        assertThat(older).isEqualTo(PlanRoute(PlanRequest.OpenTask("t1", "r1", isSample = false, source = null)))
    }

    private fun navigator() = Navigator(
        NavigationState(
            backStack = NavBackStack<NavKey>(TodoRoute),
            chatOverlayState = mutableStateOf(null),
        ),
    )

    @Test
    fun navigateToPlan_fromTodo_pushesOnTopOfTodo() {
        val navigator = navigator()

        navigator.navigate(PlanRoute())

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
    }

    @Test
    fun navigateToPlan_whenOnPlan_keepsSingleEntry() {
        val navigator = navigatorOnPlan()

        navigator.navigate(PlanRoute())

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
    }

    @Test
    fun navigateToTodo_fromPlan_popsBackToTodo() {
        val navigator = navigatorOnPlan()

        navigator.navigate(TodoRoute)

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
    }

    @Test
    fun goBack_fromPlan_returnsToTodo() {
        val navigator = navigatorOnPlan()

        navigator.goBack()

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
    }

    @Test
    fun navigateToChat_fromPlan_opensOverlayAndKeepsBackStack() {
        val navigator = navigatorOnPlan()
        val chat = ChatRoute(source = "fab")

        navigator.navigate(chat)

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
        assertThat(navigator.state.chatOverlay).isEqualTo(chat)
    }

    @Test
    fun openFromOutside_closesChatAndPopsToRootBeforeStackingTheTarget() {
        val navigator = navigatorOnPlan()
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute("chat-task"))

        navigator.openFromOutside(PlanRoute())

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun openFromOutside_toTheRoot_leavesOnlyTheRoot() {
        val navigator = navigatorOnPlan()
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute("chat-task"))

        navigator.openFromOutside(TodoRoute)

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun openFromOutside_withPlanRequest_stacksThatKeyOnTodo() {
        val navigator = navigator()
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute("chat-task"))
        val target = PlanRoute(PlanRequest.ShowToday("a"))

        navigator.openFromOutside(target)

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, target).inOrder()
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun replaceAll_withLogin_leavesOnlyLoginAndClosesChat() {
        val navigator = navigatorOnPlan()
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute("chat-task"))

        navigator.replaceAll(LoginRoute)

        assertThat(navigator.state.backStack).containsExactly(LoginRoute)
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun replaceAll_withTodo_leavesOnlyTodo() {
        val navigator = navigatorWithBackStack(SplashRoute, LoginRoute, PlanRoute())

        navigator.replaceAll(TodoRoute)

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
    }

    @Test
    fun removePreStartRoutes_removesAllSplashAndLoginEntriesAndClosesChat() {
        val navigator = navigatorWithBackStack(
            SplashRoute,
            TodoRoute,
            LoginRoute,
            SettingsRoute,
            SplashRoute,
            PlanRoute(),
        )
        navigator.navigate(ChatRoute("chat-task"))

        navigator.removePreStartRoutes()

        assertThat(navigator.state.backStack)
            .containsExactly(TodoRoute, SettingsRoute, PlanRoute()).inOrder()
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun removePreStartRoutes_whenOnlyPreStartRoutesRemain_addsTodo() {
        val navigator = navigatorWithBackStack(SplashRoute, LoginRoute)

        navigator.removePreStartRoutes()

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
    }

    @Test
    fun navigateToTab_withoutRequest_keepsTheStackedKeysRequest() {
        val navigator = navigator()
        val target = PlanRoute(PlanRequest.AddToday("a"))
        navigator.openFromOutside(target)
        navigator.navigate(SettingsRoute)

        navigator.navigate(PlanRoute())

        assertThat(navigator.state.backStack.last()).isEqualTo(target)
    }

    @Test
    fun sameTab_staysSingleInTheBackStack() {
        val navigator = navigator()
        navigator.openFromOutside(PlanRoute(PlanRequest.ShowToday("a")))
        val second = PlanRoute(PlanRequest.ShowToday("b"))
        navigator.openFromOutside(second)

        navigator.navigate(PlanRoute())

        assertThat(navigator.state.backStack.filterIsInstance<PlanRoute>()).containsExactly(second)
    }

    @Test
    fun navigateToNonChatKey_withChatOpen_closesChat() {
        val navigator = navigator()
        navigator.navigate(ChatRoute("chat-task"))

        navigator.navigate(SettingsRoute)

        assertThat(navigator.state.chatOverlay).isNull()
        assertThat(navigator.state.backStack).containsExactly(TodoRoute, SettingsRoute).inOrder()
    }

    @Test
    fun navigateToChat_leavesTheBackStackUnchanged() {
        val navigator = navigatorOnPlan()
        navigator.navigate(SettingsRoute)

        navigator.navigate(ChatRoute("chat-task"))

        assertThat(navigator.state.backStack)
            .containsExactly(TodoRoute, PlanRoute(), SettingsRoute).inOrder()
    }

    private fun navigatorWithBackStack(vararg keys: NavKey) = Navigator(
        NavigationState(
            backStack = NavBackStack(*keys),
            chatOverlayState = mutableStateOf(null),
        ),
    )

    private fun navigatorOnPlan() = navigator().also { it.navigate(PlanRoute()) }
}
