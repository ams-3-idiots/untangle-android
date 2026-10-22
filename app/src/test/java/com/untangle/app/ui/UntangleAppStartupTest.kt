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
import com.untangle.feature.chat.api.ChatRequest
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.todo.api.TodoNavKey
import io.mockk.every
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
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
            compose.runOnIdle { activity.appState.onLoginCompleted() }
            compose.waitForIdle()
            assertThat(activity.appState.topKey).isEqualTo(PlanNavKey())
            assertThat(activity.consumed).containsExactly(LINK)
            assertThat(activity.todayTodosReads).isEqualTo(0)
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
            assertThat(activity.todayTodosReads).isEqualTo(0)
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
        activity.todayTodosExist = { false }
        try {
            compose.waitForIdle()
            assertThat(activity.drawn).isEmpty()
            compose.runOnIdle { activity.authState = AuthState.Authenticated }
            compose.waitForIdle()
            assertThat(activity.appState.navigator.state.backStack).containsExactly(TodoNavKey, SettingsNavKey, CHAT).inOrder()
            assertThat(activity.drawn).containsExactly(CHAT)
            assertThat(activity.todayTodosReads).isEqualTo(0)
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

    @Test
    fun `오늘 할 일이 없으면 할 일 탭을 거치지 않고 채팅 탭에서 시작하고 뒤로 가면 할 일 탭이다`() {
        val controller = Robolectric.buildActivity(StartupActivity::class.java).setup().visible()
        val activity = controller.get()
        activity.todayTodosExist = { false }
        try {
            compose.runOnIdle { activity.authState = AuthState.Authenticated }
            compose.waitForIdle()
            assertThat(activity.drawn.single().isAutoEmptyChat()).isTrue()
            assertThat(activity.todayTodosReads).isEqualTo(1)
            val navigator = activity.appState.navigator
            assertThat(navigator.state.backStack.map { it::class }).containsExactly(TodoNavKey::class, ChatNavKey::class).inOrder()
            compose.runOnIdle { navigator.goBack() }
            compose.waitForIdle()
            assertThat(navigator.state.backStack).containsExactly(TodoNavKey)
            compose.runOnIdle { navigator.goBack() }
            assertThat(navigator.state.backStack).containsExactly(TodoNavKey)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `오늘 할 일을 읽는 동안 스플래시를 유지하고 읽기가 실패하면 할 일 탭에서 시작한다`() {
        val controller = Robolectric.buildActivity(StartupActivity::class.java).setup().visible()
        val activity = controller.get()
        val lookup = CompletableDeferred<Boolean>()
        activity.todayTodosExist = { lookup.await() }
        try {
            compose.runOnIdle { activity.authState = AuthState.Authenticated }
            compose.waitForIdle()
            assertThat(activity.drawn).isEmpty()
            assertThat(activity.startupComplete).isFalse()
            compose.runOnIdle { lookup.completeExceptionally(IllegalStateException("db")) }
            compose.waitForIdle()
            assertThat(activity.drawn).containsExactly(TodoNavKey)
            assertThat(activity.startupComplete).isTrue()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `오늘 할 일을 읽는 동안 온 링크는 판정이 끝난 뒤 채팅 탭 대신 링크 목적지로 간다`() {
        val controller = Robolectric.buildActivity(StartupActivity::class.java).setup().visible()
        val activity = controller.get()
        val lookup = CompletableDeferred<Boolean>()
        activity.todayTodosExist = { lookup.await() }
        try {
            compose.runOnIdle { activity.authState = AuthState.Authenticated }
            compose.waitForIdle()
            compose.runOnIdle { activity.pending = LINK }
            compose.waitForIdle()
            assertThat(activity.consumed).isEmpty()
            compose.runOnIdle { lookup.complete(false) }
            compose.waitForIdle()
            assertThat(activity.drawn).containsExactly(PlanNavKey())
            assertThat(activity.consumed).containsExactly(LINK)
            assertThat(activity.appState.navigator.state.backStack).containsExactly(TodoNavKey, PlanNavKey()).inOrder()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `로그인을 마치면 판정이 끝날 때까지 로그인 화면을 두고 오늘 할 일이 없으면 채팅 탭으로 간다`() {
        val controller = Robolectric.buildActivity(StartupActivity::class.java).setup().visible()
        val activity = controller.get()
        val lookup = CompletableDeferred<Boolean>()
        activity.todayTodosExist = { lookup.await() }
        try {
            compose.runOnIdle { activity.authState = AuthState.Unauthenticated }
            compose.waitForIdle()
            assertThat(activity.todayTodosReads).isEqualTo(0)
            compose.runOnIdle {
                activity.authState = AuthState.Authenticated
                activity.appState.onLoginCompleted()
            }
            compose.waitForIdle()
            assertThat(activity.appState.topKey).isEqualTo(LoginNavKey)
            compose.runOnIdle { lookup.complete(false) }
            compose.waitForIdle()
            assertThat(activity.drawn.toList()).hasSize(2)
            assertThat(activity.drawn.first()).isEqualTo(LoginNavKey)
            assertThat(activity.drawn.last().isAutoEmptyChat()).isTrue()
            assertThat(activity.appState.navigator.state.backStack.first()).isEqualTo(TodoNavKey)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun `시작 탭 판정은 오늘 할 일이 없을 때만 auto_empty 채팅 키를 낸다`() = runTest {
        assertThat(startTabKey { false }.isAutoEmptyChat()).isTrue()
        assertThat(startTabKey { true }).isNull()
        assertThat(startTabKey { throw IllegalStateException("db") }).isNull()
    }

    @Test
    fun `시작 탭 판정은 1초 안에 읽지 못하면 할 일 탭으로 두고 늦게 끝난 읽기를 쓰지 않는다`() = runTest {
        var finished = false
        val key = startTabKey {
            delay(START_TAB_TIMEOUT_MS + 1)
            finished = true
            false
        }
        assertThat(key).isNull()
        assertThat(finished).isFalse()
        assertThat(startTabKey { delay(START_TAB_TIMEOUT_MS - 1); false }.isAutoEmptyChat()).isTrue()
    }

    private fun Any?.isAutoEmptyChat() = (this as? ChatNavKey)?.request?.source == "auto_empty"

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
            activity.appState.navigator.navigate(CHAT)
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
        var todayTodosExist: suspend () -> Boolean = { true }
        var todayTodosReads = 0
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
                    todayTodosExist = { todayTodosReads++; todayTodosExist() },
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
        val CHAT = ChatNavKey(ChatRequest(id = "chat", source = "detail_split", itemId = "task"))
    }
}
