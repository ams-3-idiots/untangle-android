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
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.timer.api.TimerNavKey
import com.untangle.feature.todo.api.TodoNavKey
import com.untangle.feature.todo.api.TodoRequest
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
    fun freshActivity_startsWithHome() {
        val controller = startActivity()
        val appState = controller.get().appState

        assertThat(appState.navigator.state.backStack).containsExactly(TodoNavKey())
        assertThat(appState.currentTopLevel).isEqualTo(TodoNavKey())
        assertThat(appState.showBottomBar).isTrue()
        assertThat(appState.navigator.state.isPreStart).isFalse()
        controller.pause().stop().destroy()
    }

    @Test
    fun freshSelectedTab_keepsStartRootAndRequestWhenSwitchingTabs() {
        val selected = PlanNavKey(PlanRequest.ShowToday(id = "initial"))
        val controller = startActivity(initialKey = selected)
        try {
            val navigator = controller.get().appState.navigator
            assertThat(navigator.state.isPreStart).isFalse()
            assertThat(navigator.state.backStack).containsExactly(TodoNavKey(), selected).inOrder()

            navigator.navigate(TodoNavKey())
            assertThat(navigator.state.backStack).containsExactly(TodoNavKey())
            navigator.navigate(PlanNavKey())
            assertThat(navigator.state.backStack).containsExactly(TodoNavKey(), selected).inOrder()
            navigator.goBack()
            assertThat(navigator.state.backStack).containsExactly(TodoNavKey())
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun freshLogin_keepsProductScreensOutUntilLeavingPreStart() {
        val controller = startActivity(initialKey = LoginNavKey)
        try {
            val navigator = controller.get().appState.navigator
            assertThat(navigator.state.isPreStart).isTrue()
            assertThat(navigator.state.backStack).containsExactly(LoginNavKey)

            navigator.removePreStartRoutes()
            assertThat(navigator.state.isPreStart).isFalse()
            assertThat(navigator.state.backStack).containsExactly(TodoNavKey())
            navigator.navigate(PlanNavKey())
            assertThat(navigator.state.backStack).containsExactly(TodoNavKey(), PlanNavKey()).inOrder()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun configurationChange_keepsRestoredStackChatAndTodoSelection() {
        val controller = startActivity()
        val original = controller.get()
        openProductScreen(original.appState.navigator)
        original.appState.setSelecting(TodoNavKey::class, true)
        val configuration = Configuration(original.resources.configuration).apply {
            orientation = Configuration.ORIENTATION_LANDSCAPE
        }

        controller.configurationChange(configuration).visible()
        shadowOf(Looper.getMainLooper()).idle()

        val appState = controller.get().appState
        assertThat(controller.get()).isNotSameInstanceAs(original)
        assertThat(appState.navigator.state.backStack).containsExactly(TodoNavKey(), SettingsNavKey, CHAT).inOrder()
        assertThat(appState.currentTopLevel).isEqualTo(CHAT)
        assertThat(appState.isSelecting(TodoNavKey::class)).isTrue()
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
        assertThat(state.backStack).containsExactly(TodoNavKey(), SettingsNavKey, CHAT).inOrder()
        restored.pause().stop().destroy()
    }

    @Test
    fun restoredState_whenHomeIsTop_doesNotDuplicateHome() {
        val controller = startActivity()
        val savedState = Bundle()
        controller.pause().saveInstanceState(savedState).stop().destroy()

        val restored = startActivity(savedState)

        assertThat(restored.get().appState.navigator.state.backStack).containsExactly(TodoNavKey())
        restored.pause().stop().destroy()
    }

    @Test
    fun explicitReset_inSameActivity_replacesStackWithLoginAndClosesChat() {
        val controller = startActivity()
        val navigator = controller.get().appState.navigator
        openProductScreen(navigator)

        navigator.replaceAll(LoginNavKey)

        assertThat(navigator.state.backStack).containsExactly(LoginNavKey)
        controller.pause().stop().destroy()
    }

    @Test
    fun sessionLoss_replacesBothTopLevelStacksWithLoginAndHidesBottomBar() {
        val controller = startActivity()
        val appState = controller.get().appState
        val navigator = appState.navigator
        openProductScreen(navigator)
        navigator.navigate(PlanNavKey(PlanRequest.ShowToday(id = "r")))

        navigator.replaceAll(LoginNavKey)

        assertThat(navigator.state.backStack).containsExactly(LoginNavKey)
        assertThat(appState.currentTopLevel).isNull()
        assertThat(appState.showBottomBar).isFalse()
        navigator.removePreStartRoutes()
        assertThat(navigator.state.backStack).containsExactly(TodoNavKey())
        navigator.navigate(PlanNavKey())
        assertThat(navigator.state.backStack).containsExactly(TodoNavKey(), PlanNavKey()).inOrder()
        controller.pause().stop().destroy()
    }

    @Test
    fun planNavKey_staysSingleAndKeepsItsRequest_withAppTopLevelKeys() {
        val controller = startActivity()
        val navigator = controller.get().appState.navigator
        val target = PlanNavKey(PlanRequest.ShowToday(id = "r"))
        navigator.replaceAll(TodoNavKey())
        navigator.navigate(target)
        navigator.navigate(SettingsNavKey)

        navigator.navigate(PlanNavKey())

        assertThat(navigator.state.backStack).containsExactly(TodoNavKey(), target, SettingsNavKey).inOrder()
        controller.pause().stop().destroy()
    }

    @Test
    fun todoNavKeyWithRequest_replacesStartTabStackAndShowsIt_fromAnotherTab() {
        val controller = startActivity()
        val navigator = controller.get().appState.navigator
        val target = TodoNavKey(TodoRequest.Add(id = "r"))
        navigator.replaceAll(TodoNavKey())
        navigator.navigate(SettingsNavKey)
        navigator.navigate(PlanNavKey())

        navigator.navigate(target)

        assertThat(navigator.state.backStack).containsExactly(target)
        assertThat(controller.get().appState.currentTopLevel).isEqualTo(target)
        controller.pause().stop().destroy()
    }

    @Test
    fun restoredState_keepsBothTopLevelStacksCurrentTopLevelChatAndTodoSelection() {
        val controller = startActivity()
        val appState = controller.get().appState
        val navigator = appState.navigator
        val plan = PlanNavKey(PlanRequest.ShowToday(id = "r"))
        navigator.replaceAll(TodoNavKey())
        navigator.navigate(SettingsNavKey)
        navigator.navigate(plan)
        navigator.navigate(TimerNavKey(taskId = "task"))
        navigator.navigate(CHAT)
        appState.setSelecting(TodoNavKey::class, true)
        val savedState = Bundle()
        controller.pause().saveInstanceState(savedState).stop().destroy()

        val restored = startActivity(savedState)
        val restoredState = restored.get().appState

        val state = restoredState.navigator.state
        assertThat(state.backStack).containsExactly(TodoNavKey(), SettingsNavKey, plan, TimerNavKey(taskId = "task"), CHAT).inOrder()
        assertThat(restoredState.currentTopLevel).isEqualTo(CHAT)
        assertThat(restoredState.isSelecting(TodoNavKey::class)).isTrue()
        restoredState.navigator.goBack()
        assertThat(restoredState.currentTopLevel).isEqualTo(plan)
        restoredState.navigator.navigate(TodoNavKey())
        assertThat(state.backStack).containsExactly(TodoNavKey(), SettingsNavKey).inOrder()
        restored.pause().stop().destroy()
    }

    @Test
    fun bottomBar_showsOnTopLevelRootsOnly_andHidesWhileThatTabSelects() {
        val controller = startActivity()
        val appState = controller.get().appState
        val navigator = appState.navigator
        navigator.replaceAll(TodoNavKey())
        assertThat(appState.showBottomBar).isTrue()
        assertThat(appState.currentTopLevel).isEqualTo(TodoNavKey())

        appState.setSelecting(TodoNavKey::class, true)
        assertThat(appState.showBottomBar).isFalse()

        navigator.navigate(PlanNavKey())
        assertThat(appState.currentTopLevel).isEqualTo(PlanNavKey())
        assertThat(appState.showBottomBar).isTrue()
        appState.setSelecting(PlanNavKey::class, true)
        assertThat(appState.showBottomBar).isFalse()
        appState.setSelecting(PlanNavKey::class, false)
        assertThat(appState.showBottomBar).isTrue()

        navigator.navigate(TimerNavKey(taskId = "task"))
        assertThat(appState.showBottomBar).isFalse()

        navigator.goBack()
        navigator.goBack()
        assertThat(appState.showBottomBar).isFalse()
        appState.setSelecting(TodoNavKey::class, false)
        assertThat(appState.currentTopLevel).isEqualTo(TodoNavKey())
        assertThat(appState.showBottomBar).isTrue()

        navigator.navigate(ChatNavKey())
        assertThat(appState.currentTopLevel).isEqualTo(ChatNavKey())
        assertThat(appState.showBottomBar).isTrue()

        navigator.goBack()
        navigator.navigate(SettingsNavKey)
        assertThat(appState.showBottomBar).isFalse()
        controller.pause().stop().destroy()
    }

    private fun startActivity(
        savedState: Bundle? = null,
        initialKey: NavKey = TodoNavKey(),
    ): ActivityController<AppStateTestActivity> {
        val controller = Robolectric.buildActivity(AppStateTestActivity::class.java)
            .apply { get().initialKey = initialKey }
            .create(savedState).start().resume().visible()
        shadowOf(Looper.getMainLooper()).idle()
        return controller
    }

    private fun openProductScreen(navigator: Navigator) {
        navigator.replaceAll(TodoNavKey())
        navigator.navigate(SettingsNavKey)
        navigator.navigate(CHAT)
    }

    private companion object {
        val CHAT = ChatNavKey(ChatRequest.SplitTask(taskId = "task", id = "chat", source = "detail_split"))
    }

    class AppStateTestActivity : ComponentActivity() {
        internal lateinit var appState: UntangleAppState
        internal var initialKey: NavKey = TodoNavKey()

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent {
                appState = rememberUntangleAppState(initialKey)
            }
        }
    }
}
