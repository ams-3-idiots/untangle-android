package com.untangle.app.ui

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.todo.api.TodoNavKey
import io.mockk.every
import io.mockk.mockk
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
class UntangleAppStartupTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun `인증 확인 중에는 목적지를 만들거나 시작 화면을 걷지 않는다`() {
        val controller = Robolectric.buildActivity(StartupActivity::class.java).setup().visible()
        val activity = controller.get()
        try {
            compose.waitForIdle()
            assertThat(activity.drawn).isEmpty()
            assertThat(activity.startupComplete).isFalse()
            compose.runOnIdle { activity.authState = AuthState.Authenticated }
            compose.waitForIdle()
            assertThat(activity.drawn).containsExactly(TodoNavKey)
            assertThat(activity.startupComplete).isTrue()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `세션이 없으면 로그인만 준비하고 링크는 로그인 뒤까지 보류한다`() {
        val controller = Robolectric.buildActivity(StartupActivity::class.java).setup().visible()
        val activity = controller.get()
        try {
            compose.runOnIdle {
                activity.pending = LINK
                activity.authState = AuthState.Unauthenticated
            }
            compose.waitForIdle()
            assertThat(activity.drawn).containsExactly(LoginNavKey)
            assertThat(activity.pending).isEqualTo(LINK)
            assertThat(activity.consumed).isEmpty()
            assertThat(activity.startupComplete).isTrue()
            compose.runOnIdle { activity.authState = AuthState.Authenticated }
            compose.waitForIdle()
            assertThat(activity.appState.topKey).isEqualTo(LoginNavKey)
            assertThat(activity.pending).isEqualTo(LINK)
            assertThat(activity.consumed).isEmpty()
            compose.runOnIdle { activity.appState.navigator.removePreStartRoutes() }
            compose.waitForIdle()
            assertThat(activity.appState.topKey).isEqualTo(PlanNavKey())
            assertThat(activity.consumed).containsExactly(LINK)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `콜드 링크는 홈을 노출하지 않고 목적지에서 시작하고 웜 링크는 한 번씩 처리한다`() {
        val controller = Robolectric.buildActivity(StartupActivity::class.java).setup().visible()
        val activity = controller.get()
        try {
            compose.runOnIdle {
                activity.pending = LINK
                activity.authState = AuthState.Authenticated
            }
            compose.waitForIdle()
            assertThat(activity.drawn).containsExactly(PlanNavKey())
            assertThat(activity.consumed).containsExactly(LINK)
            assertThat(activity.startupComplete).isTrue()
            val token = activity.contentToken
            compose.runOnIdle { activity.pending = SECOND_LINK }
            compose.waitForIdle()
            assertThat(activity.consumed).containsExactly(LINK, SECOND_LINK).inOrder()
            assertThat(activity.contentToken).isSameInstanceAs(token)
            assertThat(activity.appState.navigator.state.backStack).containsExactly(TodoNavKey, PlanNavKey()).inOrder()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `복원 화면과 채팅은 인증이 확인된 뒤 유지된다`() {
        val saved = savedProductState()
        val controller = Robolectric.buildActivity(StartupActivity::class.java)
            .create(saved).start().resume().visible()
        val activity = controller.get()
        try {
            compose.waitForIdle()
            assertThat(activity.drawn).isEmpty()
            compose.runOnIdle { activity.authState = AuthState.Authenticated }
            compose.waitForIdle()
            assertThat(activity.appState.navigator.state.backStack).containsExactly(TodoNavKey, SettingsNavKey).inOrder()
            assertThat(activity.appState.navigator.state.overlay).isEqualTo(ChatNavKey(itemId = "task"))
            assertThat(activity.drawn).containsExactly(SettingsNavKey)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `복원 뒤 세션이 없으면 제품 화면과 채팅을 노출하지 않고 로그인으로 비운다`() {
        val saved = savedProductState()
        val controller = Robolectric.buildActivity(StartupActivity::class.java)
            .create(saved).start().resume().visible()
        val activity = controller.get()
        try {
            compose.runOnIdle { activity.authState = AuthState.Unauthenticated }
            compose.waitForIdle()
            assertThat(activity.drawn).containsExactly(LoginNavKey)
            assertThat(activity.appState.navigator.state.overlay).isNull()
            assertThat(activity.appState.navigator.state.backStack).containsExactly(LoginNavKey)
            assertThat(activity.startupComplete).isTrue()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `실행 중 세션 소실과 함께 온 링크는 소비하지 않는다`() {
        val controller = Robolectric.buildActivity(StartupActivity::class.java).setup().visible()
        val activity = controller.get()
        try {
            compose.runOnIdle { activity.authState = AuthState.Authenticated }
            compose.waitForIdle()
            compose.runOnIdle {
                activity.pending = LINK
                activity.authState = AuthState.Unauthenticated
            }
            compose.waitForIdle()
            assertThat(activity.appState.topKey).isEqualTo(LoginNavKey)
            assertThat(activity.pending).isEqualTo(LINK)
            assertThat(activity.consumed).isEmpty()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `인증된 세션으로 로그인 스택을 복원하면 로그인 노출 없이 홈으로 간다`() {
        val saved = savedLoginState()
        val controller = Robolectric.buildActivity(StartupActivity::class.java)
            .create(saved).start().resume().visible()
        val activity = controller.get()
        try {
            compose.runOnIdle { activity.authState = AuthState.Authenticated }
            compose.waitForIdle()
            assertThat(activity.drawn).containsExactly(TodoNavKey)
            assertThat(activity.appState.navigator.state.backStack).containsExactly(TodoNavKey)
            assertThat(activity.startupComplete).isTrue()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `인증된 세션으로 로그인 스택을 복원하면 보류 링크를 한 번 처리한다`() {
        val saved = savedLoginState()
        val controller = Robolectric.buildActivity(StartupActivity::class.java)
            .create(saved).start().resume().visible()
        val activity = controller.get()
        try {
            compose.runOnIdle {
                activity.pending = LINK
                activity.authState = AuthState.Authenticated
            }
            compose.waitForIdle()
            assertThat(activity.drawn).containsExactly(PlanNavKey())
            assertThat(activity.appState.navigator.state.backStack).containsExactly(TodoNavKey, PlanNavKey()).inOrder()
            assertThat(activity.consumed).containsExactly(LINK)
            assertThat(activity.pending).isNull()
            assertThat(activity.startupComplete).isTrue()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun savedLoginState(): Bundle {
        val controller = Robolectric.buildActivity(StartupActivity::class.java).setup().visible()
        val activity = controller.get()
        compose.runOnIdle { activity.authState = AuthState.Unauthenticated }
        compose.waitForIdle()
        val saved = Bundle()
        controller.pause().saveInstanceState(saved).stop().destroy()
        return saved
    }

    private fun savedProductState(): Bundle {
        val controller = Robolectric.buildActivity(StartupActivity::class.java).setup().visible()
        val activity = controller.get()
        compose.runOnIdle { activity.authState = AuthState.Authenticated }
        compose.waitForIdle()
        compose.runOnIdle {
            activity.appState.navigator.navigate(SettingsNavKey)
            activity.appState.navigator.navigate(ChatNavKey(itemId = "task"))
        }
        compose.waitForIdle()
        val saved = Bundle()
        controller.pause().saveInstanceState(saved).stop().destroy()
        return saved
    }

    class StartupActivity : ComponentActivity() {
        var authState by mutableStateOf<AuthState>(AuthState.Loading)
        var pending by mutableStateOf<String?>(null)
        var startupComplete by mutableStateOf(false)
        internal lateinit var appState: UntangleAppState
        val drawn = linkedSetOf<Any?>()
        val consumed = mutableListOf<String>()
        var contentToken: Any? = null
        private val handler = mockk<EntryLinkHandler> {
            every { match(any<android.net.Uri>()) } returns PlanNavKey()
        }

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            setContent {
                UntangleApp(
                    authState = authState,
                    isStartupComplete = startupComplete,
                    onReady = { startupComplete = true },
                    entryLinkHandlers = setOf(handler),
                    pendingDeepLink = pending,
                    onPendingDeepLinkTaken = { consumed += it; if (pending == it) pending = null },
                ) {
                    appState = it
                    val token = remember { Any() }
                    SideEffect { drawn += it.topKey; contentToken = token }
                    BasicText(it.topKey.toString())
                }
            }
        }
    }

    private companion object {
        const val LINK = "untangle://plan"
        const val SECOND_LINK = "untangle://plan/tasks/add"
    }
}
