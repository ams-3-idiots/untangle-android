package com.untangle.app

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
class NavigationStartupLifecycleTest {

    @Test
    fun freshActivity_startsWithSplashOnly() {
        val controller = startActivity()

        assertThat(controller.get().navigator.state.backStack).containsExactly(SplashRoute)
        controller.pause().stop().destroy()
    }

    @Test
    fun configurationChange_keepsRestoredStackAndChat() {
        val controller = startActivity()
        val original = controller.get()
        openProductScreen(original.navigator)
        val configuration = Configuration(original.resources.configuration).apply {
            orientation = Configuration.ORIENTATION_LANDSCAPE
        }

        controller.configurationChange(configuration).visible()
        shadowOf(Looper.getMainLooper()).idle()

        assertThat(controller.get()).isNotSameInstanceAs(original)
        assertThat(controller.get().navigator.state.backStack)
            .containsExactly(TodoRoute, SettingsRoute).inOrder()
        assertThat(controller.get().navigator.state.overlay).isEqualTo(ChatRoute(itemId = "task"))
        controller.pause().stop().destroy()
    }

    @Test
    fun restoredState_withNewActivityOwner_keepsBackStackAndChat() {
        val controller = startActivity()
        openProductScreen(controller.get().navigator)
        val savedState = Bundle()
        controller.pause().saveInstanceState(savedState).stop().destroy()

        val restored = startActivity(savedState)

        assertThat(restored.get().navigator.state.backStack)
            .containsExactly(TodoRoute, SettingsRoute).inOrder()
        assertThat(restored.get().navigator.state.overlay).isEqualTo(ChatRoute(itemId = "task"))
        restored.pause().stop().destroy()
    }

    @Test
    fun restoredState_whenSplashIsTop_doesNotDuplicateSplash() {
        val controller = startActivity()
        val savedState = Bundle()
        controller.pause().saveInstanceState(savedState).stop().destroy()

        val restored = startActivity(savedState)

        assertThat(restored.get().navigator.state.backStack).containsExactly(SplashRoute)
        restored.pause().stop().destroy()
    }

    @Test
    fun explicitReset_inSameActivity_replacesStackWithSplashAndClosesChat() {
        val controller = startActivity()
        val navigator = controller.get().navigator
        openProductScreen(navigator)

        navigator.replaceAll(SplashRoute)

        assertThat(navigator.state.backStack).containsExactly(SplashRoute)
        assertThat(navigator.state.overlay).isNull()
        controller.pause().stop().destroy()
    }

    @Test
    fun planRoute_staysSingleAndKeepsItsRequest_withAppTopLevelKeys() {
        val controller = startActivity()
        val navigator = controller.get().navigator
        val target = PlanRoute(PlanRequest.ShowToday(id = "r"))
        navigator.replaceAll(TodoRoute)
        navigator.navigate(target)
        navigator.navigate(SettingsRoute)

        navigator.navigate(PlanRoute())

        assertThat(navigator.state.backStack).containsExactly(TodoRoute, target, SettingsRoute).inOrder()
        controller.pause().stop().destroy()
    }

    @Test
    fun restoredState_keepsBothTopLevelStacksCurrentTopLevelAndChat() {
        val controller = startActivity()
        val navigator = controller.get().navigator
        val plan = PlanRoute(PlanRequest.ShowToday(id = "r"))
        navigator.replaceAll(TodoRoute)
        navigator.navigate(SettingsRoute)
        navigator.navigate(plan)
        navigator.navigate(TimerRoute(taskId = "task"))
        navigator.navigate(ChatRoute(itemId = "task"))
        val savedState = Bundle()
        controller.pause().saveInstanceState(savedState).stop().destroy()

        val restored = startActivity(savedState)

        val state = restored.get().navigator.state
        assertThat(state.stacks.map { it.toList() }).containsExactly(
            emptyList<NavKey>(),
            listOf(TodoRoute, SettingsRoute),
            listOf(plan, TimerRoute(taskId = "task")),
        ).inOrder()
        assertThat(state.backStack).containsExactly(TodoRoute, SettingsRoute, plan, TimerRoute(taskId = "task")).inOrder()
        assertThat(state.overlay).isEqualTo(ChatRoute(itemId = "task"))
        restored.pause().stop().destroy()
    }

    private fun startActivity(savedState: Bundle? = null): ActivityController<NavigationTestActivity> {
        val controller = Robolectric.buildActivity(NavigationTestActivity::class.java)
            .create(savedState).start().resume().visible()
        shadowOf(Looper.getMainLooper()).idle()
        return controller
    }

    private fun openProductScreen(navigator: Navigator) {
        navigator.replaceAll(TodoRoute)
        navigator.navigate(SettingsRoute)
        navigator.navigate(ChatRoute(itemId = "task"))
    }

    class NavigationTestActivity : ComponentActivity() {
        lateinit var navigator: Navigator

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent {
                navigator = rememberUntangleNavigator()
            }
        }
    }
}
