package com.untangle.app.ui

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.navigation.Navigator
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.splash.api.SplashNavKey
import com.untangle.feature.todo.api.TodoNavKey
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
    fun `Splash에서 Todo로 이동하며 여백이 바뀌어도 중복 키 없이 그린다`() {
        val controller = Robolectric.buildActivity(EntriesTestActivity::class.java)
            .create().start().resume().visible()
        val activity = controller.get()
        try {
            compose.onNodeWithTag("splash").assertHeightIsEqualTo(320.dp)
            compose.runOnIdle { activity.bottomPadding = 40.dp }
            compose.onNodeWithTag("splash").assertHeightIsEqualTo(320.dp)

            compose.runOnIdle {
                activity.navigator.replaceAll(TodoNavKey)
                activity.bottomPadding = 80.dp
            }
            compose.onNodeWithTag("todo").assertHeightIsEqualTo(240.dp).performClick()
            compose.runOnIdle { activity.bottomPadding = 112.dp }
            compose.onNodeWithTag("todo").assertHeightIsEqualTo(208.dp).assertTextEquals("todo:1")
            assertThat(activity.viewModels.getValue("todo").distinct()).hasSize(1)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `탭 전환과 상세 back과 요청 교체는 VM과 저장 상태를 보존하고 Login 교체는 VM을 해제한다`() {
        val controller = Robolectric.buildActivity(EntriesTestActivity::class.java)
            .create().start().resume().visible()
        val activity = controller.get()
        val navigator = activity.navigator
        fun move(action: () -> Unit) {
            compose.runOnIdle(action)
            compose.waitForIdle()
        }
        try {
            move {
                navigator.replaceAll(TodoNavKey)
                activity.bottomPadding = 80.dp
            }
            compose.onNodeWithTag("todo").performClick()
            move { navigator.navigate(PlanNavKey(PlanRequest.ShowToday(id = "a"))) }
            compose.onNodeWithTag("plan").performClick()
            move {
                navigator.navigate(SettingsNavKey)
                activity.bottomPadding = 0.dp
            }
            compose.onNodeWithTag("detail").assertTextEquals("detail:0")
            move {
                activity.onBackPressedDispatcher.onBackPressed()
                activity.bottomPadding = 80.dp
            }
            compose.onNodeWithTag("plan").assertTextEquals("plan:1")
            move { navigator.navigate(TodoNavKey) }
            compose.onNodeWithTag("todo").assertTextEquals("todo:1")
            move {
                navigator.navigate(SettingsNavKey)
                activity.bottomPadding = 0.dp
            }
            compose.onNodeWithTag("detail").assertTextEquals("detail:0")
            move {
                activity.onBackPressedDispatcher.onBackPressed()
                activity.bottomPadding = 80.dp
            }
            compose.onNodeWithTag("todo").assertTextEquals("todo:1")
            move { navigator.navigate(PlanNavKey()) }
            move { navigator.navigate(PlanNavKey(PlanRequest.ShowToday(id = "b"))) }
            compose.onNodeWithTag("plan").assertTextEquals("plan:1")

            val todoViewModel = activity.viewModels.getValue("todo").distinct().single()
            val planViewModel = activity.viewModels.getValue("plan").distinct().single()
            assertThat(todoViewModel).isNotSameInstanceAs(planViewModel)
            assertThat(todoViewModel.cleared).isFalse()
            assertThat(planViewModel.cleared).isFalse()
            move { navigator.replaceAll(LoginNavKey) }
            compose.onNodeWithTag("login").assertTextEquals("login:0")
            assertThat(todoViewModel.cleared).isTrue()
            assertThat(planViewModel.cleared).isTrue()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    class ProbeViewModel : ViewModel() {
        var cleared = false

        override fun onCleared() {
            cleared = true
        }
    }

    class EntriesTestActivity : ComponentActivity() {
        lateinit var navigator: Navigator
        var bottomPadding by mutableStateOf(0.dp)
        val viewModels = mutableMapOf<String, MutableList<ProbeViewModel>>()

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent {
                navigator = rememberUntangleAppState().navigator
                val provider = entryProvider {
                    entry<SplashNavKey> { ProbeScreen("splash") }
                    entry<LoginNavKey> { ProbeScreen("login") }
                    entry<TodoNavKey> { ProbeScreen("todo") }
                    entry<PlanNavKey>(clazzContentKey = { PlanNavKey::class.java.name }) {
                        ProbeScreen("plan")
                    }
                    entry<SettingsNavKey> { ProbeScreen("detail") }
                }
                Box(modifier = Modifier.size(240.dp, 320.dp)) {
                    Scaffold(
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        bottomBar = { Box(modifier = Modifier.height(bottomPadding)) },
                    ) { padding ->
                        AppNavDisplay(
                            navigator = navigator,
                            entryProvider = provider,
                            padding = padding,
                        )
                    }
                }
            }
        }

        @Composable
        private fun ProbeScreen(name: String) {
            val probeViewModel = viewModel<ProbeViewModel>()
            SideEffect { viewModels.getOrPut(name) { mutableListOf() }.add(probeViewModel) }
            var count by rememberSaveable { mutableIntStateOf(0) }
            BasicText(
                text = "$name:$count",
                modifier = Modifier.fillMaxSize().testTag(name).clickable { count++ },
            )
        }
    }
}
