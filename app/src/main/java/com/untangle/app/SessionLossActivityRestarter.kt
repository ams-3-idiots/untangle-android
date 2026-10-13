package com.untangle.app

import android.content.Context
import android.content.Intent
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import dagger.hilt.android.qualifiers.ApplicationContext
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
    private val restartActivity: () -> Unit,
    private val scope: CoroutineScope,
) : DefaultLifecycleObserver {

    @Inject
    internal constructor(
        tokenManager: TokenManager,
        @ApplicationContext context: Context,
    ) : this(
        authState = tokenManager.authState,
        processLifecycle = ProcessLifecycleOwner.get().lifecycle,
        restartActivity = { context.startActivity(mainActivityRestartIntent(context)) },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    )

    private val started = AtomicBoolean(false)
    private var previousAuthState: AuthState? = null
    private var isForeground = processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    private var restartPending = false

    fun start() {
        if (!started.compareAndSet(false, true)) return
        processLifecycle.addObserver(this)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            authState.collect(::onAuthStateChanged)
        }
    }

    override fun onStart(owner: LifecycleOwner) {
        isForeground = true
        restartIfReady()
    }

    override fun onStop(owner: LifecycleOwner) {
        isForeground = false
    }

    private fun onAuthStateChanged(current: AuthState) {
        val sessionWasLost =
            previousAuthState == AuthState.Authenticated && current == AuthState.Unauthenticated
        previousAuthState = current
        if (!sessionWasLost) return

        restartPending = true
        restartIfReady()
    }

    private fun restartIfReady() {
        if (!isForeground || !restartPending) return
        restartPending = false
        restartActivity()
    }
}

internal fun mainActivityRestartIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java).addFlags(
        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK,
    )
