package com.untangle.app

import android.app.Application
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.Navigator
import com.untangle.core.navigation.key.LoginRoute
import com.untangle.core.navigation.key.PlanRoute
import com.untangle.core.navigation.key.SplashRoute
import com.untangle.core.navigation.key.TodoRoute
import com.untangle.core.navigation.request.PlanRequest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class TabAwareEntriesTest {

    @Test
    fun planViewModel_survivesTabSwitchesAndRequestReplacement_andIsClearedWhenTabStacksEmpty() {
        val controller = Robolectric.buildActivity(EntriesTestActivity::class.java)
            .create().start().resume().visible()
        val activity = controller.get()
        val navigator = activity.navigator
        navigator.replaceAll(TodoRoute)
        settle()

        navigator.navigate(PlanRoute(PlanRequest.ShowToday(id = "a")))
        settle()
        navigator.navigate(TodoRoute)
        settle()
        navigator.navigate(PlanRoute())
        settle()
        navigator.navigate(PlanRoute(PlanRequest.ShowToday(id = "b")))
        settle()

        val planViewModel = activity.planViewModels.distinct().single()
        assertThat(planViewModel.cleared).isFalse()
        navigator.replaceAll(LoginRoute)
        settle()
        assertThat(planViewModel.cleared).isTrue()
        controller.pause().stop().destroy()
    }

    private fun settle() {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
    }

    class ProbeViewModel : ViewModel() {
        var cleared = false

        override fun onCleared() {
            cleared = true
        }
    }

    class EntriesTestActivity : ComponentActivity() {
        lateinit var navigator: Navigator
        val planViewModels = mutableListOf<ProbeViewModel>()

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent {
                navigator = rememberUntangleNavigator()
                val provider = entryProvider {
                    entry<SplashRoute> {}
                    entry<LoginRoute> {}
                    entry<TodoRoute> {}
                    entry<PlanRoute>(clazzContentKey = { PlanRoute::class.java.name }) {
                        planViewModels += viewModel<ProbeViewModel>()
                    }
                }
                NavDisplay(
                    entries = rememberTabAwareEntries(navigator.state, provider),
                    onBack = navigator::goBack,
                )
            }
        }
    }
}
