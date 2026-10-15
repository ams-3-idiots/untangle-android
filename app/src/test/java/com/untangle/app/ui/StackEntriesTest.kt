package com.untangle.app.ui

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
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
import com.untangle.core.navigation.rememberStackEntries
import com.untangle.core.navigation.request.PlanRequest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class StackEntriesTest {
    // 프레임을 테스트 시계로 돌린다. 샌드박스에 남은 Choreographer에 기대면 다른 Compose 테스트 뒤에서 재구성이 멈춘다.
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun planViewModel_survivesTopLevelSwitchesAndRequestReplacement_andIsClearedWhenTopLevelStacksEmpty() {
        val controller = Robolectric.buildActivity(EntriesTestActivity::class.java)
            .create().start().resume().visible()
        val activity = controller.get()
        val navigator = activity.navigator
        fun move(action: () -> Unit) {
            compose.runOnIdle(action)
            compose.waitForIdle()
        }
        move { navigator.replaceAll(TodoRoute) }

        move { navigator.navigate(PlanRoute(PlanRequest.ShowToday(id = "a"))) }
        move { navigator.navigate(TodoRoute) }
        move { navigator.navigate(PlanRoute()) }
        move { navigator.navigate(PlanRoute(PlanRequest.ShowToday(id = "b"))) }

        val planViewModel = activity.planViewModels.distinct().single()
        assertThat(planViewModel.cleared).isFalse()
        move { navigator.replaceAll(LoginRoute) }
        assertThat(planViewModel.cleared).isTrue()
        controller.pause().stop().destroy()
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
                navigator = rememberUntangleAppState().navigator
                val provider = entryProvider {
                    entry<SplashRoute> {}
                    entry<LoginRoute> {}
                    entry<TodoRoute> {}
                    entry<PlanRoute>(clazzContentKey = { PlanRoute::class.java.name }) {
                        planViewModels += viewModel<ProbeViewModel>()
                    }
                }
                NavDisplay(
                    entries = rememberStackEntries(navigator.state, provider),
                    onBack = navigator::goBack,
                )
            }
        }
    }
}
