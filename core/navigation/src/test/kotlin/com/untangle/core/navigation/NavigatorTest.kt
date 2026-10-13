package com.untangle.core.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

class NavigatorTest {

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

    private fun navigator() = Navigator(
        NavigationState(
            backStack = NavBackStack<NavKey>(TodoRoute),
            chatOverlayState = mutableStateOf(null),
            pendingTodoState = mutableStateOf(null),
            pendingPlanTodoState = mutableStateOf(null),
            pendingPlanTodayState = mutableStateOf(null),
            pendingAddTodoState = mutableStateOf(false),
            pendingDismissTodoSheetsState = mutableStateOf(false),
        ),
    )

    @Test
    fun requestOpenTodo_recordsIdAndReturnsHome() {
        val navigator = navigator()
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute("chat-task"))

        navigator.requestOpenTodo("a")

        assertThat(navigator.state.pendingTodoId).isEqualTo("a")
        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun consumePendingTodo_clearsId() {
        val navigator = navigator()
        navigator.requestOpenTodo("a")

        navigator.consumePendingTodo()

        assertThat(navigator.state.pendingTodoId).isNull()
    }

    @Test
    fun consumePendingTodo_twice_doesNotRevive() {
        val navigator = navigator()
        navigator.requestOpenTodo("a")

        navigator.consumePendingTodo()
        navigator.consumePendingTodo()

        assertThat(navigator.state.pendingTodoId).isNull()
    }

    @Test
    fun requestAddTodo_raisesTheSignalAndReturnsHome() {
        val navigator = navigator()
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute("chat-task"))

        navigator.requestAddTodo()

        assertThat(navigator.state.pendingAddTodo).isTrue()
        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun requestHome_returnsHomeAndRequestsTodoSheetsToClose() {
        val navigator = navigator()
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute("chat-task"))

        navigator.requestHome()

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
        assertThat(navigator.state.chatOverlay).isNull()
        assertThat(navigator.state.pendingDismissTodoSheets).isTrue()
    }

    @Test
    fun consumePendingAddTodo_clearsTheSignal_andItDoesNotRevive() {
        val navigator = navigator()
        navigator.requestAddTodo()

        navigator.consumePendingAddTodo()
        navigator.consumePendingAddTodo()

        assertThat(navigator.state.pendingAddTodo).isFalse()
    }

    @Test
    fun addTodoSignal_isSeparateFromTheTodoSignal() {
        val navigator = navigator()

        navigator.requestOpenTodo("a")

        assertThat(navigator.state.pendingAddTodo).isFalse()
    }

    @Test
    fun newestExternalRequest_replacesEveryOlderRequest() {
        val navigator = navigator()

        navigator.requestOpenTodo("old")
        navigator.requestAddTodo()
        assertThat(navigator.state.pendingTodoId).isNull()
        assertThat(navigator.state.pendingAddTodo).isTrue()
        assertThat(navigator.state.pendingDismissTodoSheets).isFalse()

        navigator.requestHome()
        assertThat(navigator.state.pendingTodoId).isNull()
        assertThat(navigator.state.pendingAddTodo).isFalse()
        assertThat(navigator.state.pendingDismissTodoSheets).isTrue()

        navigator.requestOpenTodo("new")
        assertThat(navigator.state.pendingTodoId).isEqualTo("new")
        assertThat(navigator.state.pendingAddTodo).isFalse()
        assertThat(navigator.state.pendingDismissTodoSheets).isFalse()

        navigator.requestPlanAddToday()
        assertThat(navigator.state.pendingTodoId).isNull()
        assertThat(navigator.state.pendingPlanToday).isEqualTo(PlanTodayRequest.Add)
        assertThat(navigator.state.pendingDismissTodoSheets).isTrue()
    }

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
    fun requestOpenTodo_fromPlan_recordsIdAndReturnsHome() {
        val navigator = navigatorOnPlan()

        navigator.requestOpenTodo("a")

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
        assertThat(navigator.state.pendingTodoId).isEqualTo("a")
    }

    @Test
    fun requestAddTodo_fromPlan_raisesTheSignalAndReturnsHome() {
        val navigator = navigatorOnPlan()

        navigator.requestAddTodo()

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
        assertThat(navigator.state.pendingAddTodo).isTrue()
    }

    @Test
    fun requestHome_fromPlan_returnsHomeAndRequestsTodoSheetsToClose() {
        val navigator = navigatorOnPlan()

        navigator.requestHome()

        assertThat(navigator.state.backStack).containsExactly(TodoRoute)
        assertThat(navigator.state.pendingDismissTodoSheets).isTrue()
    }

    @Test
    fun requestOpenPlanTodo_fromChatAndSettings_landsOnPlanTabWithIdAndClosesChat() {
        val navigator = navigator()
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute("chat-task"))

        navigator.requestOpenPlanTodo("a")

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
        assertThat(navigator.state.pendingPlanTodoId).isEqualTo("a")
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun requestOpenPlanTodo_raisesTheTodoSheetDismissSignal() {
        val navigator = navigator()

        navigator.requestOpenPlanTodo("a")

        assertThat(navigator.state.pendingDismissTodoSheets).isTrue()
    }

    @Test
    fun requestOpenPlanTodo_whenOnPlan_keepsSingleEntry() {
        val navigator = navigatorOnPlan()

        navigator.requestOpenPlanTodo("a")

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
        assertThat(navigator.state.pendingPlanTodoId).isEqualTo("a")
    }

    @Test
    fun consumePendingPlanTodo_clearsId_andItDoesNotRevive() {
        val navigator = navigator()
        navigator.requestOpenPlanTodo("a")

        navigator.consumePendingPlanTodo()
        navigator.consumePendingPlanTodo()

        assertThat(navigator.state.pendingPlanTodoId).isNull()
    }

    @Test
    fun requestOpenPlanTodo_clearsThePendingTodoId() {
        val navigator = navigator()
        navigator.requestOpenTodo("old")

        navigator.requestOpenPlanTodo("new")

        assertThat(navigator.state.pendingTodoId).isNull()
        assertThat(navigator.state.pendingPlanTodoId).isEqualTo("new")
    }

    @Test
    fun laterExternalRequests_clearThePlanTodoId() {
        val navigator = navigator()

        navigator.requestOpenPlanTodo("a")
        navigator.requestOpenTodo("b")
        assertThat(navigator.state.pendingPlanTodoId).isNull()

        navigator.requestOpenPlanTodo("a")
        navigator.requestHome()
        assertThat(navigator.state.pendingPlanTodoId).isNull()

        navigator.requestOpenPlanTodo("a")
        navigator.requestAddTodo()
        assertThat(navigator.state.pendingPlanTodoId).isNull()
    }

    @Test
    fun requestPlanToday_fromChatAndSettings_landsOnPlanTabWithOpenSignalAndClosesChat() {
        val navigator = navigator()
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute("chat-task"))

        navigator.requestPlanToday()

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
        assertThat(navigator.state.pendingPlanToday).isEqualTo(PlanTodayRequest.Open)
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun requestPlanAddToday_fromChatAndSettings_landsOnPlanTabWithAddSignalAndClosesChat() {
        val navigator = navigator()
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute("chat-task"))

        navigator.requestPlanAddToday()

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
        assertThat(navigator.state.pendingPlanToday).isEqualTo(PlanTodayRequest.Add)
        assertThat(navigator.state.chatOverlay).isNull()
    }

    @Test
    fun requestPlanToday_whenOnPlan_keepsSingleEntry() {
        val navigator = navigatorOnPlan()

        navigator.requestPlanToday()

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
        assertThat(navigator.state.pendingPlanToday).isEqualTo(PlanTodayRequest.Open)
    }

    @Test
    fun requestPlanAddToday_whenOnPlan_keepsSingleEntry() {
        val navigator = navigatorOnPlan()

        navigator.requestPlanAddToday()

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, PlanRoute()).inOrder()
        assertThat(navigator.state.pendingPlanToday).isEqualTo(PlanTodayRequest.Add)
    }

    @Test
    fun planTodayRequests_raiseTheTodoSheetDismissSignal() {
        val navigator = navigator()

        navigator.requestPlanToday()
        assertThat(navigator.state.pendingDismissTodoSheets).isTrue()

        navigator.consumePendingDismissTodoSheets()
        navigator.requestPlanAddToday()
        assertThat(navigator.state.pendingDismissTodoSheets).isTrue()
    }

    @Test
    fun consumePendingPlanToday_clearsTheSignal_andItDoesNotRevive() {
        val navigator = navigator()

        navigator.requestPlanToday()
        navigator.consumePendingPlanToday()
        navigator.consumePendingPlanToday()
        assertThat(navigator.state.pendingPlanToday).isNull()

        navigator.requestPlanAddToday()
        navigator.consumePendingPlanToday()
        navigator.consumePendingPlanToday()
        assertThat(navigator.state.pendingPlanToday).isNull()
    }

    @Test
    fun planTodayRequests_clearEveryOlderSignal() {
        val navigator = navigator()

        navigator.requestOpenTodo("a")
        navigator.requestPlanToday()
        assertThat(navigator.state.pendingTodoId).isNull()

        navigator.requestOpenPlanTodo("b")
        navigator.requestPlanAddToday()
        assertThat(navigator.state.pendingPlanTodoId).isNull()

        navigator.requestAddTodo()
        navigator.requestPlanToday()
        assertThat(navigator.state.pendingAddTodo).isFalse()
    }

    @Test
    fun laterExternalRequests_clearThePlanTodaySignal() {
        val navigator = navigator()

        navigator.requestPlanToday()
        navigator.requestOpenTodo("a")
        assertThat(navigator.state.pendingPlanToday).isNull()

        navigator.requestPlanAddToday()
        navigator.requestHome()
        assertThat(navigator.state.pendingPlanToday).isNull()

        navigator.requestPlanToday()
        navigator.requestAddTodo()
        assertThat(navigator.state.pendingPlanToday).isNull()

        navigator.requestPlanAddToday()
        navigator.requestOpenPlanTodo("a")
        assertThat(navigator.state.pendingPlanToday).isNull()
    }

    @Test
    fun requestPlanAddToday_afterPlanToday_replacesOpenWithAdd() {
        val navigator = navigator()

        navigator.requestPlanToday()
        navigator.requestPlanAddToday()

        assertThat(navigator.state.pendingPlanToday).isEqualTo(PlanTodayRequest.Add)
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

    private fun navigatorOnPlan() = navigator().also { it.navigate(PlanRoute()) }
}
