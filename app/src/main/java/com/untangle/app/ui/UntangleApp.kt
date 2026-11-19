package com.untangle.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.untangle.app.navigation.TOP_LEVEL_NAV_ITEMS
import com.untangle.core.auth.AuthState
import com.untangle.core.deeplink.EntryLinkHandler
import com.untangle.core.designsystem.component.UntangleBottomBar
import com.untangle.core.designsystem.component.UntangleBottomBarItem
import com.untangle.core.designsystem.component.UntangleSnackbar
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.TrackPageJank
import com.untangle.core.ui.TrackScreenViewEvent
import com.untangle.feature.chat.chatEntry
import com.untangle.feature.chat.api.ChatNavKey
import com.untangle.feature.login.api.LoginNavKey
import com.untangle.feature.login.loginEntry
import com.untangle.feature.notice.api.NoticeNavKey
import com.untangle.feature.notice.noticeEntry
import com.untangle.feature.plan.api.PlanNavKey
import com.untangle.feature.plan.planEntry
import com.untangle.feature.settings.api.CalendarLinkNavKey
import com.untangle.feature.settings.api.NotificationSettingsNavKey
import com.untangle.feature.settings.api.PrivacyNavKey
import com.untangle.feature.settings.api.SettingsNavKey
import com.untangle.feature.settings.settingsEntry
import com.untangle.feature.timer.api.TimerNavKey
import com.untangle.feature.timer.timerEntry
import com.untangle.feature.todo.api.TodoNavKey
import com.untangle.feature.todo.todoEntry

@Composable
internal fun UntangleApp(
    authState: AuthState,
    isStartupComplete: Boolean,
    onReady: () -> Unit,
    entryLinkHandlers: Set<EntryLinkHandler>,
    pendingDeepLink: String?,
    onPendingDeepLinkTaken: (String) -> Unit,
    onCalendarPermissionGranted: () -> Unit = {},
    content: @Composable (UntangleAppState) -> Unit = { UntangleAppContent(it, onCalendarPermissionGranted) },
) {
    if (authState == AuthState.Loading) return
    val isSessionMissing = authState == AuthState.Unauthenticated
    val appState = rememberUntangleAppState(if (isSessionMissing) LoginNavKey else TodoNavKey())
    val navigator = appState.navigator
    val isProductScreen = !navigator.state.isPreStart
    val shouldExitRestoredLogin = !isStartupComplete && !isSessionMissing && !isProductScreen
    val destination = remember(pendingDeepLink, authState, isProductScreen, entryLinkHandlers) {
        pendingDeepLink?.takeIf { !isSessionMissing && isProductScreen }?.toUri()?.let { uri ->
            entryLinkHandlers.firstNotNullOfOrNull { it.match(uri) }
        }
    }
    LaunchedEffect(isSessionMissing, isProductScreen, shouldExitRestoredLogin, pendingDeepLink, destination) {
        if (isSessionMissing && isProductScreen) {
            navigator.replaceAll(LoginNavKey)
        } else if (shouldExitRestoredLogin) {
            navigator.removePreStartRoutes()
        } else if (destination != null) {
            navigator.navigate(destination)
            pendingDeepLink?.let(onPendingDeepLinkTaken)
        }
    }
    if (isSessionMissing && isProductScreen) return
    if (shouldExitRestoredLogin) return
    if (!isStartupComplete && destination != null) return

    // 스플래시가 pre-draw를 막으므로 onDraw에서 준비 완료를 알리면 해제되지 않는다.
    Box(
        modifier = Modifier.fillMaxSize().onGloballyPositioned { onReady() },
    ) {
        content(appState)
    }
}

@Composable
private fun UntangleAppContent(appState: UntangleAppState, onCalendarPermissionGranted: () -> Unit) {
    val navigator = appState.navigator
    val snackbarHostState = remember { SnackbarHostState() }

    val onShowSnackbar: suspend (String, String?) -> Boolean = { message, actionLabel ->
        snackbarHostState.showSnackbar(
            message = message,
            actionLabel = actionLabel,
            duration = SnackbarDuration.Indefinite,
        ) == SnackbarResult.ActionPerformed
    }

    val topKey = appState.topKey
    val showBottomBar = appState.showBottomBar

    TrackPageJank(pageName = topKey?.let { key -> key::class.simpleName } ?: "Unknown")
    TrackScreenViewEvent(screenName = topKey.analyticsScreenName())

    val entryProvider = entryProvider {
        loginEntry(navigator)
        todoEntry(
            navigator = navigator,
            onShowSnackbar = onShowSnackbar,
            onSelectionModeChange = { appState.setSelecting(TodoNavKey::class, it) },
        )
        settingsEntry(navigator, onShowSnackbar, onCalendarPermissionGranted)
        timerEntry(navigator, onShowSnackbar)
        noticeEntry(navigator)
        planEntry(navigator, onShowSnackbar, onSelectionModeChange = { appState.setSelecting(PlanNavKey::class, it) })
        chatEntry(onShowSnackbar)
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                UntangleBottomBar {
                    TOP_LEVEL_NAV_ITEMS.forEach { (navKey, navItem) ->
                        UntangleBottomBarItem(
                            selected = navKey::class == appState.currentTopLevel?.let { it::class },
                            onClick = { navigator.navigate(navKey) },
                            icon = navItem.icon(),
                            label = stringResource(navItem.labelTextId),
                            modifier = when (navKey) {
                                is ChatNavKey -> Modifier.testTag(CHAT_FAB_TEST_TAG)
                                is PlanNavKey -> Modifier.testTag(PLAN_TAB_TEST_TAG)
                                else -> Modifier
                            },
                            keepIconColors = navItem.keepIconColors,
                        )
                    }
                }
            }
        },
        snackbarHost = {
            val dimens = UntangleTheme.dimens
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .then(if (showBottomBar) Modifier else Modifier.navigationBarsPadding())
                    .padding(start = dimens.space4, end = dimens.space4, bottom = dimens.space3),
                snackbar = { UntangleSnackbar(it) },
            )
        },
    ) { padding ->
        AppNavDisplay(
            navigator = navigator,
            entryProvider = entryProvider,
            padding = padding,
        )
    }
}

internal fun NavKey?.analyticsScreenName(): String = when (this) {
    LoginNavKey -> "login"
    is TodoNavKey -> "home"
    is PlanNavKey -> "plan"
    SettingsNavKey -> "settings"
    PrivacyNavKey -> "privacy"
    NotificationSettingsNavKey -> "notification_settings"
    is CalendarLinkNavKey -> "calendar_link"
    is NoticeNavKey -> "notice"
    is TimerNavKey -> "timer"
    is ChatNavKey -> "chat"
    else -> "unknown"
}

private const val CHAT_FAB_TEST_TAG = "chat_fab"

private const val PLAN_TAB_TEST_TAG = "plan_tab"

