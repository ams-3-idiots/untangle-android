package com.untangle.app.ui

import android.app.Application
import android.content.res.Configuration
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.key.ChatRoute
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.SettingsRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TimerRoute
import com.untangle.core.navigation.key.TodoRoute
import com.untangle.core.navigation.request.PlanRequest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class UntangleAppStateTest {

    @Test
    fun freshActivity_startsWithSplashOnly() {
        val controller = startActivity()
        val appState = controller.get().appState

        assertThat(appState.navigator.state.backStack).containsExactly(SplashRoute)
        assertThat(appState.currentTab).isNull()
        assertThat(appState.showBottomBar).isFalse()
        controller.pause().stop().destroy()
    }

    @Test
    fun configurationChange_keepsRestoredStackChatAndTodoSelection() {
        val controller = startActivity()
        val original = controller.get()
        openProductScreen(original.appState.navigator)
        original.appState.todoSelecting = true
        val configuration = Configuration(original.resources.configuration).apply {
            orientation = Configuration.ORIENTATION_LANDSCAPE
        }

        controller.configurationChange(configuration).visible()
        shadowOf(Looper.getMainLooper()).idle()

        val appState = controller.get().appState
        assertThat(controller.get()).isNotSameInstanceAs(original)
        assertThat(appState.navigator.state.backStack).containsExactly(TodoRoute, SettingsRoute).inOrder()
        assertThat(appState.navigator.state.overlay).isEqualTo(ChatRoute(itemId = "task"))
        assertThat(appState.currentTab).isEqualTo(TodoRoute)
        assertThat(appState.todoSelecting).isTrue()
        controller.pause().stop().destroy()
    }

    @Test
    fun restoredState_withNewActivityOwner_keepsBackStackAndChat() {
        val controller = startActivity()
        openProductScreen(controller.get().appState.navigator)
        val savedState = Bundle()
        controller.pause().saveInstanceState(savedState).stop().destroy()

        val restored = startActivity(savedState)

        val state = restored.get().appState.navigator.state
        assertThat(state.backStack).containsExactly(TodoRoute, SettingsRoute).inOrder()
        assertThat(state.overlay).isEqualTo(ChatRoute(itemId = "task"))
        restored.pause().stop().destroy()
    }

    @Test
    fun restoredState_whenSplashIsTop_doesNotDuplicateSplash() {
        val controller = startActivity()
        val savedState = Bundle()
        controller.pause().saveInstanceState(savedState).stop().destroy()

        val restored = startActivity(savedState)

        assertThat(restored.get().appState.navigator.state.backStack).containsExactly(SplashRoute)
        restored.pause().stop().destroy()
    }

    @Test
    fun explicitReset_inSameActivity_replacesStackWithSplashAndClosesChat() {
        val controller = startActivity()
        val navigator = controller.get().appState.navigator
        openProductScreen(navigator)

        navigator.replaceAll(SplashRoute)

        assertThat(navigator.state.backStack).containsExactly(SplashRoute)
        assertThat(navigator.state.overlay).isNull()
        controller.pause().stop().destroy()
    }

    @Test
    fun sessionLoss_replacesBothTabStacksWithLoginAndHidesBottomBar() {
        val controller = startActivity()
        val appState = controller.get().appState
        val navigator = appState.navigator
        openProductScreen(navigator)
        navigator.navigate(PlanRoute(PlanRequest.ShowToday(id = "r")))

        navigator.replaceAll(LoginRoute)

        assertThat(navigator.state.backStack).containsExactly(LoginRoute)
        assertThat(navigator.state.stacks.drop(1).flatten()).isEmpty()
        assertThat(appState.currentTab).isNull()
        assertThat(appState.showBottomBar).isFalse()
        controller.pause().stop().destroy()
    }

    @Test
    fun planTab_staysSingleAndKeepsItsRequest_withAppTabKeys() {
        val controller = startActivity()
        val navigator = controller.get().appState.navigator
        val target = PlanRoute(PlanRequest.ShowToday(id = "r"))
        navigator.replaceAll(TodoRoute)
        navigator.navigate(target)
        navigator.navigate(SettingsRoute)

        navigator.navigate(PlanRoute())

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, target, SettingsRoute).inOrder()
        controller.pause().stop().destroy()
    }

    @Test
    fun restoredState_keepsBothTabStacksCurrentTabChatAndTodoSelection() {
        val controller = startActivity()
        val appState = controller.get().appState
        val navigator = appState.navigator
        val plan = PlanRoute(PlanRequest.ShowToday(id = "r"))
        navigator.replaceAll(TodoRoute)
        navigator.navigate(SettingsRoute)
        navigator.navigate(plan)
        navigator.navigate(TimerRoute(taskId = "task"))
        navigator.navigate(ChatRoute(itemId = "task"))
        appState.todoSelecting = true
        val savedState = Bundle()
        controller.pause().saveInstanceState(savedState).stop().destroy()

        val restored = startActivity(savedState)
        val restoredState = restored.get().appState

        val state = restoredState.navigator.state
        assertThat(state.stacks.map { it.toList() }).containsExactly(
            emptyList<NavKey>(),
            listOf(TodoRoute, SettingsRoute),
            listOf(plan, TimerRoute(taskId = "task")),
        ).inOrder()
        assertThat(state.backStack).containsExactly(TodoRoute, SettingsRoute, plan, TimerRoute(taskId = "task")).inOrder()
        assertThat(state.overlay).isEqualTo(ChatRoute(itemId = "task"))
        assertThat(restoredState.currentTab).isEqualTo(plan)
        assertThat(restoredState.todoSelecting).isTrue()
        restored.pause().stop().destroy()
    }

    @Test
    fun bottomBar_showsOnTabRootsOnly_andHidesWhileTodoTabSelects() {
        val controller = startActivity()
        val appState = controller.get().appState
        val navigator = appState.navigator
        navigator.replaceAll(TodoRoute)
        assertThat(appState.showBottomBar).isTrue()
        assertThat(appState.currentTab).isEqualTo(TodoRoute)

        appState.todoSelecting = true
        assertThat(appState.showBottomBar).isFalse()

        navigator.navigate(PlanRoute())
        assertThat(appState.currentTab).isEqualTo(PlanRoute())
        assertThat(appState.showBottomBar).isTrue()

        navigator.navigate(TimerRoute(taskId = "task"))
        assertThat(appState.showBottomBar).isFalse()

        navigator.goBack()
        navigator.goBack()
        appState.todoSelecting = false
        assertThat(appState.currentTab).isEqualTo(TodoRoute)
        assertThat(appState.showBottomBar).isTrue()

        navigator.navigate(SettingsRoute)
        assertThat(appState.showBottomBar).isFalse()
        controller.pause().stop().destroy()
    }

    private fun startActivity(savedState: Bundle? = null): ActivityController<AppStateTestActivity> {
        val controller = Robolectric.buildActivity(AppStateTestActivity::class.java)
            .create(savedState).start().resume().visible()
        shadowOf(Looper.getMainLooper()).idle()
        return controller
    }

    private fun openProductScreen(navigator: Navigator) {
        navigator.replaceAll(TodoRoute)
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute(itemId = "task"))
    }

    class AppStateTestActivity : ComponentActivity() {
        internal lateinit var appState: UntangleAppState

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent {
                appState = rememberUntangleAppState()
            }
        }
    }
}
