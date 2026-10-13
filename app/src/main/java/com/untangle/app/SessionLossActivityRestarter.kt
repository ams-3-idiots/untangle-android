package com.untangle.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class SessionLossActivityRestarter internal constructor(
    private val authState: StateFlow<AuthState>,
    private val processLifecycle: Lifecycle,
    private val registerActivityLifecycleCallbacks: (Application.ActivityLifecycleCallbacks) -> Unit,
    private val restartActivity: () -> Unit,
    private val scope: CoroutineScope,
) : DefaultLifecycleObserver, Application.ActivityLifecycleCallbacks {

    @Inject
    internal constructor(
        tokenManager: TokenManager,
        application: Application,
    ) : this(
        authState = tokenManager.authState,
        processLifecycle = ProcessLifecycleOwner.get().lifecycle,
        registerActivityLifecycleCallbacks = application::registerActivityLifecycleCallbacks,
        restartActivity = { application.startActivity(mainActivityRestartIntent(application)) },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    )

    private val started = AtomicBoolean(false)
    private var previousAuthState: AuthState? = null
    private var startedActivityCount = 0
    private var restartPending = false

    fun start() {
        if (!started.compareAndSet(false, true)) return
        processLifecycle.addObserver(this)
        registerActivityLifecycleCallbacks(this)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            authState.collect(::onAuthStateChanged)
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        restartIfReady()
    }

    override fun onActivityStarted(activity: Activity) {
        startedActivityCount += 1
        if (startedActivityCount == 1) restartIfReady()
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivityCount -= 1
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private fun onAuthStateChanged(current: AuthState) {
        val sessionWasLost =
            previousAuthState == AuthState.Authenticated && current == AuthState.Unauthenticated
        previousAuthState = current
        if (!sessionWasLost) return

        restartPending = true
        restartIfReady()
    }

    private fun restartIfReady() {
        // ProcessLifecycleOwner는 ON_STOP을 지연하므로 시작된 Activity 신호도 함께 확인한다.
        if (
            !processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
            startedActivityCount == 0 ||
            !restartPending
        ) return
        restartPending = false
        restartActivity()
    }
}

internal fun mainActivityRestartIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java).addFlags(
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK,
    )
