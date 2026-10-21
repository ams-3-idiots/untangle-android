package com.untangle.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavKey
import com.untangle.core.auth.AuthState
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.todo.api.TodoNavKey

@Composable
internal fun AppStartup(
    authState: AuthState,
    isStartupComplete: Boolean,
    onReady: () -> Unit,
    entryLinkHandlers: Set<EntryLinkHandler>,
    pendingDeepLink: String?,
    onPendingDeepLinkTaken: (String) -> Unit,
    content: @Composable (UntangleAppState) -> Unit,
) {
    if (authState == AuthState.Loading) return
    val isSessionMissing = authState == AuthState.Unauthenticated
    val appState = rememberUntangleAppState(if (isSessionMissing) LoginNavKey else TodoNavKey)
    val navigator = appState.navigator
    val isProductScreen = !navigator.state.isPreStart
    val destination = remember(pendingDeepLink, authState, isProductScreen, entryLinkHandlers) {
        pendingDeepLink?.takeIf { !isSessionMissing && isProductScreen }?.toUri()?.let { uri ->
            entryLinkHandlers.firstNotNullOfOrNull { it.match(uri) }
        }
    }
    LaunchedEffect(isSessionMissing, isProductScreen, pendingDeepLink, destination) {
        if (isSessionMissing && isProductScreen) {
            navigator.replaceAll(LoginNavKey)
        } else if (destination != null) {
            navigator.navigate(destination)
            pendingDeepLink?.let(onPendingDeepLinkTaken)
        }
    }
    if (isSessionMissing && isProductScreen) return
    if (!isStartupComplete && destination != null) return

    // 스플래시가 pre-draw를 막으므로 onDraw에서 준비 완료를 알리면 해제되지 않는다.
    Box(
        modifier = Modifier.fillMaxSize().onGloballyPositioned { onReady() },
    ) {
        content(appState)
    }
}
