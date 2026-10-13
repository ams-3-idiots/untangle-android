package com.untangle.app

import android.app.Activity
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.common.truth.Truth.assertThat
import com.untangle.core.auth.AuthState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionLossActivityRestarterTest {

    @Test
    fun `포그라운드의 직접 세션 소실은 즉시 한 번 재시작한다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val lifecycleOwner = TestLifecycleOwner().apply { moveTo(Lifecycle.Event.ON_START) }
        var restartCount = 0
        val restarter = SessionLossActivityRestarter(
            authState = authState,
            processLifecycle = lifecycleOwner.lifecycle,
            registerActivityLifecycleCallbacks = {},
            restartActivity = { restartCount += 1 },
            scope = backgroundScope,
        )

        restarter.start()
        runCurrent()
        restarter.onActivityStarted(Activity())
        authState.value = AuthState.Unauthenticated
        runCurrent()

        assertThat(restartCount).isEqualTo(1)
    }

    @Test
    fun `백그라운드의 직접 세션 소실은 전면 복귀까지 미루고 한 번만 재시작한다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val lifecycleOwner = TestLifecycleOwner().apply { moveTo(Lifecycle.Event.ON_CREATE) }
        var restartCount = 0
        val restarter = SessionLossActivityRestarter(
            authState = authState,
            processLifecycle = lifecycleOwner.lifecycle,
            registerActivityLifecycleCallbacks = {},
            restartActivity = { restartCount += 1 },
            scope = backgroundScope,
        )

        restarter.start()
        runCurrent()
        authState.value = AuthState.Unauthenticated
        runCurrent()
        assertThat(restartCount).isEqualTo(0)

        restarter.onActivityStarted(Activity())
        lifecycleOwner.moveTo(Lifecycle.Event.ON_START)
        assertThat(restartCount).isEqualTo(1)

        lifecycleOwner.moveTo(Lifecycle.Event.ON_STOP)
        lifecycleOwner.moveTo(Lifecycle.Event.ON_START)
        assertThat(restartCount).isEqualTo(1)
    }

    @Test
    fun `Activity가 멈춘 직후 process lifecycle이 아직 STARTED여도 재시작을 미룬다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val lifecycleOwner = TestLifecycleOwner().apply { moveTo(Lifecycle.Event.ON_START) }
        var restartCount = 0
        val restarter = SessionLossActivityRestarter(
            authState = authState,
            processLifecycle = lifecycleOwner.lifecycle,
            registerActivityLifecycleCallbacks = {},
            restartActivity = { restartCount += 1 },
            scope = backgroundScope,
        )

        restarter.start()
        runCurrent()
        val activity = Activity()
        restarter.onActivityStarted(activity)
        restarter.onActivityStopped(activity)
        authState.value = AuthState.Unauthenticated
        runCurrent()
        assertThat(restartCount).isEqualTo(0)

        restarter.onActivityStarted(Activity())
        assertThat(restartCount).isEqualTo(1)
    }

    @Test
    fun `로딩에서 미인증으로 끝나는 콜드스타트는 재시작하지 않는다`() = runTest {
        assertNoRestartFor(AuthState.Loading, AuthState.Unauthenticated)
    }

    @Test
    fun `미인증에서 인증되는 로그인은 재시작하지 않는다`() = runTest {
        assertNoRestartFor(AuthState.Unauthenticated, AuthState.Authenticated)
    }

    @Test
    fun `인증에서 로딩을 거친 미인증은 직접 전이가 아니므로 재시작하지 않는다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val lifecycleOwner = TestLifecycleOwner().apply { moveTo(Lifecycle.Event.ON_START) }
        var restartCount = 0
        val restarter = SessionLossActivityRestarter(
            authState = authState,
            processLifecycle = lifecycleOwner.lifecycle,
            registerActivityLifecycleCallbacks = {},
            restartActivity = { restartCount += 1 },
            scope = backgroundScope,
        )

        restarter.start()
        runCurrent()
        restarter.onActivityStarted(Activity())
        authState.value = AuthState.Loading
        runCurrent()
        authState.value = AuthState.Unauthenticated
        runCurrent()

        assertThat(restartCount).isEqualTo(0)
    }

    @Test
    fun `start를 두 번 불러도 직접 세션 소실을 중복 관찰하지 않는다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val lifecycleOwner = TestLifecycleOwner().apply { moveTo(Lifecycle.Event.ON_START) }
        var restartCount = 0
        val restarter = SessionLossActivityRestarter(
            authState = authState,
            processLifecycle = lifecycleOwner.lifecycle,
            registerActivityLifecycleCallbacks = {},
            restartActivity = { restartCount += 1 },
            scope = backgroundScope,
        )

        restarter.start()
        restarter.start()
        runCurrent()
        restarter.onActivityStarted(Activity())
        authState.value = AuthState.Unauthenticated
        runCurrent()

        assertThat(restartCount).isEqualTo(1)
    }

    @Test
    fun `서로 다른 직접 세션 소실 전이는 각각 한 번 재시작한다`() = runTest {
        val authState = MutableStateFlow<AuthState>(AuthState.Authenticated)
        val lifecycleOwner = TestLifecycleOwner().apply { moveTo(Lifecycle.Event.ON_START) }
        var restartCount = 0
        val restarter = SessionLossActivityRestarter(
            authState = authState,
            processLifecycle = lifecycleOwner.lifecycle,
            registerActivityLifecycleCallbacks = {},
            restartActivity = { restartCount += 1 },
            scope = backgroundScope,
        )

        restarter.start()
        runCurrent()
        restarter.onActivityStarted(Activity())
        authState.value = AuthState.Unauthenticated
        runCurrent()
        authState.value = AuthState.Authenticated
        runCurrent()
        authState.value = AuthState.Unauthenticated
        runCurrent()

        assertThat(restartCount).isEqualTo(2)
    }

    @Test
    fun `재시작 Intent는 MainActivity 새 작업만 열고 외부 진입을 싣지 않는다`() {
        val intent = mainActivityRestartIntent(RuntimeEnvironment.getApplication())

        assertThat(intent.component?.className).isEqualTo(MainActivity::class.java.name)
        assertThat(intent.flags).isEqualTo(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK,
        )
        assertThat(intent.data).isNull()
        assertThat(intent.extras).isNull()
    }

    private suspend fun kotlinx.coroutines.test.TestScope.assertNoRestartFor(
        initial: AuthState,
        next: AuthState,
    ) {
        val authState = MutableStateFlow(initial)
        val lifecycleOwner = TestLifecycleOwner().apply { moveTo(Lifecycle.Event.ON_START) }
        var restartCount = 0
        val restarter = SessionLossActivityRestarter(
            authState = authState,
            processLifecycle = lifecycleOwner.lifecycle,
            registerActivityLifecycleCallbacks = {},
            restartActivity = { restartCount += 1 },
            scope = backgroundScope,
        )

        restarter.start()
        runCurrent()
        restarter.onActivityStarted(Activity())
        authState.value = next
        runCurrent()

        assertThat(restartCount).isEqualTo(0)
    }

    private class TestLifecycleOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)

        override val lifecycle: Lifecycle = registry

        fun moveTo(event: Lifecycle.Event) {
            registry.handleLifecycleEvent(event)
        }
    }
}
